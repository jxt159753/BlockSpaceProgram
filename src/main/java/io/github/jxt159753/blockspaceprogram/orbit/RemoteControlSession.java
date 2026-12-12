package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.orbit.mixin.RemotePlayerListAccess;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class RemoteControlSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String RETURN_TAG = "BlockSpaceProgramRemoteReturn";

    private RemoteControlSession() {}

    public static boolean active(@Nullable Entity entity) {
        return entity instanceof ServerPlayer player && player.getPersistentData().contains(RETURN_TAG);
    }

    static Status availability(ServerPlayer player, UUID shipId) {
        return target(player, shipId).status();
    }

    static void start(ServerPlayer player, UUID shipId) {
        start(player, shipId, () -> target(player, shipId));
    }

    static void startFromHull(ServerPlayer player, AssembledShipEntity ship, BlockPos clickedHull) {
        start(player, ship.getUUID(), () -> liveTarget(player, ship, clickedHull));
    }

    private static void start(ServerPlayer player, UUID shipId, Supplier<Target> resolveTarget) {
        var target = resolveTarget.get();
        if (target.status() != Status.READY) {
            player.displayClientMessage(target.status().message(), true);
            return;
        }

        var origin = player.serverLevel();
        var localPosition = player.position();
        var server = origin.getServer();
        var data = OrbitalSavedData.get(server);
        var orbitalOrigin = OrbitalRegion.inSpace(player) ? OrbitalRegion.get(server).captureRemoteOrigin(player, data) : null;
        var point = new RemoteControlReturn(origin.dimension(), SableShipFlight.worldPosition(player),
                player.getYRot(), player.getXRot(), Optional.ofNullable(orbitalOrigin));

        var event = NeoForge.EVENT_BUS.post(new ShipRemoteControlEvent(player, shipId, target.live(), target.stored()));
        if (event.isCanceled()) {
            player.displayClientMessage(event.cancellationReason() == null ? text("denied") : event.cancellationReason(), true);
            return;
        }
        if (player.serverLevel() != origin || !player.position().equals(localPosition) || !target.equals(resolveTarget.get())) {
            player.displayClientMessage(Status.UNAVAILABLE.message(), true);
            return;
        }

        var encoded = RemoteControlReturn.CODEC.encodeStart(NbtOps.INSTANCE, point);
        encoded.error().ifPresent(error -> LOGGER.warn("Could not encode remote return for {}: {}", player.getUUID(), error.message()));
        var saved = encoded.result().orElse(null);
        if (saved == null) {
            player.displayClientMessage(Status.UNAVAILABLE.message(), true);
            return;
        }

        player.stopUsingItem();
        player.getPersistentData().put(RETURN_TAG, saved);
        if (!persistOrigin(player, saved)) {
            player.getPersistentData().remove(RETURN_TAG);
            player.displayClientMessage(text("save_failed"), true);
            return;
        }

        RemoteControlNetworking.sendSessionState(player, true);
        try {
            boolean boarded = target.live() == null
                    ? OrbitalRegion.get(server).boardStoredProbe(player, data, target.stored())
                    : target.live().activeFlight().boardProbeCore(player);
            if (boarded) {
                player.displayClientMessage(text("started", Component.keybind("key.sneak")), true);
                return;
            }
        } catch (RuntimeException error) {
            LOGGER.warn("Could not start remote control of ship {}", shipId, error);
        }
        finish(player, Status.UNAVAILABLE.message());
    }

    private static Target target(ServerPlayer player, UUID id) {
        if (!ModList.get().isLoaded("sable") || player instanceof FakePlayer) {
            return Target.HIDDEN;
        }
        var server = player.getServer();
        var data = OrbitalSavedData.get(server);
        var stored = data.flyingShip(id);
        if (stored != null) {
            if (!OrbitalNetworking.seesStoredShip(player, id)
                    || !OrbitalShipPropulsion.hasWorkingProbeCore(server.registryAccess(), stored.shipData())) {
                return Target.HIDDEN;
            }
            return new Target(null, stored, playerStatus(player, stored.ownerId()));
        }

        // The map shows the player's carried ship and the already streamed local orbital contacts.
        var carried = SableShipFlight.carriedShip(player);
        AssembledShipEntity live = carried != null && carried.getUUID().equals(id) ? carried : null;
        if (live == null && OrbitalRegion.inSpace(player) && player.serverLevel().getEntity(id) instanceof AssembledShipEntity ship
                && ship.activeFlight() != null && ship.isAlive() && !ship.isBenchmark()) {
            var region = OrbitalRegion.get(server);
            var position = region.observerPosition(player, data);
            var state = region.absoluteShipState(ship, data);
            if (state != null && position != null && (OrbitalTimeWarp.isPrivateWorld(server)
                    || state.position().distanceToSqr(position) <= OrbitalRegion.CONTACT_RANGE * OrbitalRegion.CONTACT_RANGE)) {
                live = ship;
            }
        }
        return liveTarget(player, live, null);
    }

    private static Target liveTarget(ServerPlayer player, @Nullable AssembledShipEntity live, @Nullable BlockPos clickedHull) {
        if (player instanceof FakePlayer || live == null || !live.isAlive() || live.isBenchmark()
                || live.design() == null || !live.design().hasWorkingProbeCore(live.damagedParts())) {
            return Target.HIDDEN;
        }
        var flight = live.activeFlight();
        if (flight == null || clickedHull != null && !flight.canReachHull(player, clickedHull)) {
            return Target.HIDDEN;
        }
        var status = playerStatus(player, live.owner());
        if (status == Status.READY) {
            if (live.hasPhysicalPilot()) {
                status = Status.SEAT_OCCUPIED;
            } else if (live.getPassengers().stream().anyMatch(live::isProbePilot)) {
                status = Status.REMOTE_OCCUPIED;
            } else if (!flight.canBoardProbeCore()) {
                status = Status.UNAVAILABLE;
            }
        }
        return new Target(live, null, status);
    }

    private static Status playerStatus(ServerPlayer player, @Nullable UUID owner) {
        if (!ShipServerConfig.ALLOW_REMOTE_CONTROL.get()) {
            return Status.DISABLED;
        }
        if (!authorized(player, owner)) {
            return Status.FORBIDDEN;
        }
        if (active(player) || player.getRootVehicle() instanceof AssembledShipEntity) {
            return Status.PILOTING;
        }
        return player.isPassenger() || !player.isAlive() || player.isSpectator() || player.isSleeping()
                || player.isChangingDimension() || player.containerMenu != player.inventoryMenu
                || !player.inventoryMenu.getCarried().isEmpty() ? Status.UNAVAILABLE : Status.READY;
    }

    private static boolean authorized(ServerPlayer player, @Nullable UUID owner) {
        return mayControl(player.getUUID(), owner, player.hasPermissions(2),
                player.getServer().isSingleplayerOwner(player.getGameProfile()),
                id -> BlockSpaceProgram.facilities().sharesOwner(player, id));
    }

    static boolean mayControl(UUID player, @Nullable UUID owner, boolean operator, boolean host, Predicate<UUID> sameTeam) {
        return operator || host || owner != null && (owner.equals(player) || sameTeam.test(owner));
    }

    static boolean recoverOnLogin(ServerPlayer player) {
        if (!active(player)) {
            return false;
        }
        if (ModList.get().isLoaded("sable")) {
            // The remote return takes precedence over Sable's saved plot login point.
            SableShipFlight.clearPendingPlotTeleport(player);
        }
        finish(player, text("returned"));
        return true;
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(player) || player.isChangingDimension()) {
            return;
        }
        if (!(player.getVehicle() instanceof AssembledShipEntity ship) || !ship.isProbePilot(player)) {
            // Failed returns can be retried after a transient dimension or mount veto.
            if (player.tickCount % 5 == 0) {
                finish(player, text("connection_lost"));
            }
        } else if (ship.hasPhysicalPilot()) {
            finish(player, text("seat_priority"));
        } else if (ship.getFirstPassenger() != player) {
            finish(player, Status.REMOTE_OCCUPIED.message());
        } else if (!ship.isAlive() || !ship.isPilot(player) || !ShipServerConfig.ALLOW_REMOTE_CONTROL.get()) {
            finish(player, text("connection_lost"));
        }
    }

    public static boolean endFromSeat(ServerPlayer player) {
        if (!active(player) || !AssembledShipEntity.isAtProbeControls(player)) {
            return false;
        }
        finish(player, text("returned"));
        return true;
    }

    static boolean detach(ServerPlayer player) {
        player.removeVehicle();
        if (player.isPassenger()) {
            return false;
        }
        if (ModList.get().isLoaded("sable")) {
            SableShipFlight.clearTracking(player);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        player.resetFallDistance();
        return true;
    }

    private static void finish(ServerPlayer player, Component message) {
        var vehicle = player.getVehicle();
        if (!detach(player)) {
            return;
        }
        if (vehicle instanceof AssembledShipEntity ship) {
            // Sable restores the seat position on dismount, so update passengers before teleporting.
            player.connection.send(new ClientboundSetPassengersPacket(ship));
        }
        OrbitalRegion.clearSavedPassenger(player);
        var server = player.getServer();
        var result = RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, player.getPersistentData().get(RETURN_TAG));
        result.error().ifPresent(error -> LOGGER.warn("Invalid remote return for {}: {}", player.getUUID(), error.message()));
        var point = result.result().orElse(null);
        var level = point == null ? null : server.getLevel(point.dimension());
        boolean returned;
        if (level == null) {
            if (point != null) {
                LOGGER.warn("Remote return dimension {} is missing for {}", point.dimension().location(), player.getUUID());
            }
            returned = returnToSpawn(player);
        } else if (point.orbit().isPresent() && ModList.get().isLoaded("sable")
                && level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            try {
                returned = OrbitalRegion.get(server).restoreRemoteOrigin(player, OrbitalSavedData.get(server), level,
                        point.orbit().get(), point.yaw(), point.pitch());
            } catch (RuntimeException error) {
                LOGGER.warn("Invalid orbital remote return for {}", player.getUUID(), error);
                returned = returnToSpawn(player);
            }
        } else {
            returned = move(player, level, point.position(), point.yaw(), point.pitch());
        }
        if (returned) {
            OrbitalRegion.configurePlayer(player, OrbitalRegion.inSpace(player));
            player.getPersistentData().remove(RETURN_TAG);
            savePlayer(player);
            RemoteControlNetworking.sendSessionState(player, false);
            player.displayClientMessage(message, true);
        }
    }

    private static boolean returnToSpawn(ServerPlayer player) {
        var spawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.PLACE_PORTAL_TICKET);
        return move(player, spawn.newLevel(), spawn.pos(), spawn.yRot(), spawn.xRot());
    }

    private static boolean move(ServerPlayer player, ServerLevel level, Vec3 position, float yaw, float pitch) {
        level.getChunkAt(BlockPos.containing(position));
        if (ModList.get().isLoaded("sable")) {
            return SableShipFlight.movePlayer(player, level, position, Vec3.ZERO, yaw, pitch);
        }
        if (player.serverLevel() == level) {
            player.connection.teleport(position.x, position.y, position.z, yaw, pitch);
            player.connection.resetPosition();
        } else if (player.changeDimension(new DimensionTransition(level, position, Vec3.ZERO, yaw, pitch,
                DimensionTransition.PLACE_PORTAL_TICKET)) == null) {
            return false;
        }
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        return true;
    }

    private static boolean persistOrigin(ServerPlayer player, Tag saved) {
        savePlayer(player);
        // Vanilla logs write failures and returns normally. Verify the record before moving the player.
        var file = player.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        try {
            var data = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (saved.equals(data.getCompound("NeoForgeData").get(RETURN_TAG))) {
                return true;
            }
            LOGGER.warn("Remote return record was not saved for {}", player.getUUID());
        } catch (IOException error) {
            LOGGER.warn("Could not read the saved remote return for {}", player.getUUID(), error);
        }
        return false;
    }

    private static void savePlayer(ServerPlayer player) {
        ((RemotePlayerListAccess) player.getServer().getPlayerList()).blockspaceprogram$savePlayer(player);
    }

    static Component text(String key, Object... args) {
        return Component.translatable("remote.blockspaceprogram." + key, args);
    }

    public enum Status {
        HIDDEN("unavailable"), READY("start_tip"), FORBIDDEN("forbidden"), DISABLED("disabled"),
        REMOTE_OCCUPIED("remote_occupied"), SEAT_OCCUPIED("seat_occupied"), PILOTING("piloting"), UNAVAILABLE("unavailable");

        private final String key;

        Status(String key) {
            this.key = key;
        }

        public Component message() {
            return text(key);
        }
    }

    private record Target(@Nullable AssembledShipEntity live, @Nullable OrbitingShip stored, Status status) {
        private static final Target HIDDEN = new Target(null, null, Status.HIDDEN);
    }
}
