package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.orbit.mixin.RemotePlayerListAccess;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class RemoteControlSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String RETURN = "BlockSpaceProgramProbeCoreReturn";

    private RemoteControlSession() {}

    public static boolean locked(Entity entity) {
        return entity instanceof ServerPlayer player && player.getPersistentData().contains(RETURN, Tag.TAG_COMPOUND);
    }

    public static boolean available(ServerPlayer player, UUID id) {
        return target(player, id) != null;
    }

    public static boolean start(ServerPlayer player, UUID id) {
        var target = target(player, id);
        if (target == null) {
            message(player, "unavailable");
            return false;
        }
        var originLevel = player.serverLevel();
        var origin = player.position();
        var event = NeoForge.EVENT_BUS.post(new ShipRemoteControlEvent(player, id, target.live(), target.stored()));
        if (event.isCanceled()) {
            if (event.getReason() == null) {
                message(player, "denied");
            } else {
                player.displayClientMessage(event.getReason(), true);
            }
            return false;
        }
        if (player.serverLevel() != originLevel || !player.position().equals(origin) || (target = target(player, id)) == null) {
            message(player, "unavailable");
            return false;
        }

        var server = originLevel.getServer();
        var data = OrbitalSavedData.get(server);
        var saved = new CompoundTag();
        saved.putString("dimension", originLevel.dimension().location().toString());
        saved.putDouble("x", origin.x);
        saved.putDouble("y", origin.y);
        saved.putDouble("z", origin.z);
        saved.putFloat("yaw", player.getYRot());
        saved.putFloat("pitch", player.getXRot());
        if (originLevel.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            var point = OrbitalRegion.get(server).captureReturnPoint(player, data);
            if (point != null) {
                saved.put("orbit", point);
            }
        }
        player.closeContainer();
        player.stopUsingItem();
        player.getPersistentData().put(RETURN, saved);
        // Persist the origin before the player can leave it. Autosave can then safely save a remote pilot.
        savePlayer(player);
        try {
            boolean boarded = target.live() == null
                    ? OrbitalRegion.get(server).boardStoredShip(player, data, target.stored())
                    : target.live().activeFlight().boardControlCore(player);
            if (boarded) {
                message(player, "started", Component.keybind("key.sneak"));
                return true;
            }
        } catch (RuntimeException ex) {
            LOGGER.warn("Could not start remote control of {}", id, ex);
        }
        finish(player, "unavailable");
        return false;
    }

    private static @Nullable Target target(ServerPlayer player, UUID id) {
        if (!ModList.get().isLoaded("sable") || !ShipServerConfig.ALLOW_REMOTE_CONTROL.get() || locked(player)
                || player instanceof FakePlayer || player.isPassenger() || player.isSpectator()
                || player.isSleeping() || player.isChangingDimension() || !player.isAlive()) {
            return null;
        }
        var server = player.serverLevel().getServer();
        var stored = OrbitalSavedData.get(server).ship(id);
        if (stored != null) {
            return canControl(player, stored.ownerId())
                    && OrbitalShipPropulsion.hasWorkingControlCore(server.registryAccess(), stored.shipData())
                    ? new Target(null, stored) : null;
        }
        for (var level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof AssembledShipEntity ship && ship.activeFlight() != null) {
                var design = ship.design();
                return ship.isAlive() && !ship.isBenchmark() && ship.getPassengers().isEmpty()
                        && canControl(player, ship.owner()) && design != null
                        && design.hasWorkingControlCore(ship.damagedParts()) ? new Target(ship, null) : null;
            }
        }
        return null;
    }

    private static boolean canControl(ServerPlayer player, @Nullable UUID owner) {
        return player.hasPermissions(2) || player.serverLevel().getServer().isSingleplayerOwner(player.getGameProfile())
                || owner != null && BlockSpaceProgram.facilities().sharesOwner(player, owner);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && locked(player)) {
            finish(player, "returned");
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !locked(player)) {
            return;
        }
        if (!(player.getVehicle() instanceof AssembledShipEntity ship) || !ship.isRemotePilot(player)) {
            if (player.tickCount % 5 == 0) {
                finish(player, "returned");
            }
        } else if (ship.getPassengers().stream().anyMatch(passenger -> passenger != player && !ship.isRemotePilot(passenger))) {
            finish(player, "seat_priority");
        } else if (!ship.isAlive() || !ship.isPilot(player) || !ShipServerConfig.ALLOW_REMOTE_CONTROL.get()) {
            finish(player, "connection_lost");
        }
    }

    public static boolean endFromSeat(ServerPlayer player) {
        if (!locked(player) || !(player.getVehicle() instanceof AssembledShipEntity ship) || !ship.isRemotePilot(player)) {
            return false;
        }
        finish(player, "returned");
        return true;
    }

    private static void finish(ServerPlayer player, String reason) {
        var persistent = player.getPersistentData();
        var origin = persistent.getCompound(RETURN);
        if (player.getVehicle() instanceof AssembledShipEntity ship && ship.isRemotePilot(player) && ship.activeFlight() != null) {
            ship.activeFlight().clearControlCoreInput();
        }
        if (player.isPassenger()) {
            player.removeVehicle();
            if (player.isPassenger()) {
                return;
            }
        }
        // A fast-moving Sable plot can still be the player's movement reference after dismounting.
        if (ModList.get().isLoaded("sable")) {
            SableShipFlight.clearTracking(player);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        var server = player.serverLevel().getServer();
        persistent.remove(OrbitalRegion.PLAYER_RETURN);
        var dimension = ResourceLocation.tryParse(origin.getString("dimension"));
        var level = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        var position = new Vec3(origin.getDouble("x"), origin.getDouble("y"), origin.getDouble("z"));
        float yaw = origin.getFloat("yaw");
        float pitch = origin.getFloat("pitch");
        if (level == null || !Double.isFinite(position.lengthSqr())) {
            level = server.overworld();
            position = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        }
        boolean returned;
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE) && origin.contains("orbit", Tag.TAG_COMPOUND)
                && ModList.get().isLoaded("sable")) {
            player.setYRot(yaw);
            player.setXRot(pitch);
            persistent.put(OrbitalRegion.PLAYER_RETURN, origin.getCompound("orbit"));
            OrbitalRegion.get(server).onLogin(player, OrbitalSavedData.get(server));
            returned = !persistent.contains(OrbitalRegion.PLAYER_RETURN);
            persistent.remove(OrbitalRegion.PLAYER_RETURN);
        } else {
            returned = move(player, level, position, yaw, pitch);
        }
        if (returned) {
            player.resetFallDistance();
            persistent.remove(RETURN);
            savePlayer(player);
            message(player, reason);
        }
    }

    private static boolean move(ServerPlayer player, ServerLevel level, Vec3 position, float yaw, float pitch) {
        level.getChunkAt(BlockPos.containing(position));
        if (ModList.get().isLoaded("sable")) {
            return SableShipFlight.movePlayer(player, level, position,
                    Vec3.ZERO, yaw, pitch);
        }
        if (player.serverLevel() == level) {
            player.connection.teleport(position.x, position.y, position.z, yaw, pitch);
            player.connection.resetPosition();
        } else if (player.changeDimension(new DimensionTransition(level, position, Vec3.ZERO, yaw, pitch,
                DimensionTransition.PLACE_PORTAL_TICKET)) == null) {
            return false;
        }
        player.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private static void savePlayer(ServerPlayer player) {
        ((RemotePlayerListAccess) player.serverLevel().getServer().getPlayerList()).bspProbeCore$savePlayer(player);
    }

    private static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("remote.blockspaceprogram." + key, args), true);
    }

    private record Target(@Nullable AssembledShipEntity live, @Nullable OrbitingShip stored) {}
}
