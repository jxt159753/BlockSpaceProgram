package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.RendezvousInput;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Craft;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Mount;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortLayout;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNameNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNameNetworking.Name;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoval;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRemoveEvent.Source;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapClient;
import io.github.jxt159753.blockspaceprogram.client.OrbitalRegionClient;
import io.github.jxt159753.blockspaceprogram.client.OrbitalTimeWarpHud;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverFailure;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class OrbitalNetworking {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int TRAJECTORY_INTERVAL = 4;
    // A respawn replaces the player entity but keeps the connection and its client-side ship cache.
    private static final Map<ServerGamePacketListenerImpl, OrbitalShipTracker> SHIP_TRACKERS = new WeakHashMap<>();
    private static final Set<ServerGamePacketListenerImpl> LIVE_TRAJECTORIES = Collections.newSetFromMap(new WeakHashMap<>());

    private OrbitalNetworking() {}

    public static void register(IEventBus modBus) {
        EvaFlight.register();
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onDimensionChange);
        modBus.addListener(OrbitalNetworking::registerPayloads);
        modBus.addListener(RemoteControlNetworking::register);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onLogin);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onLogout);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onStarted);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::onStopping);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::beforeServerTick);
        NeoForge.EVENT_BUS.addListener(OrbitalNetworking::afterServerTick);
        NeoForge.EVENT_BUS.addListener(OrbitalTimeWarp::register);
        NeoForge.EVENT_BUS.addListener(ShipOrbitCommands::register);
        NeoForge.EVENT_BUS.addListener(RemoteControlSession::registerCommands);
        ShipRemoval.setOrbitalCleanup((server, ship) -> OrbitalSavedData.get(server).remove(ship));
        if (ModList.get().isLoaded("sable")) {
            SableShipFlight.setOrbitClock(server -> OrbitalSavedData.get(server).orbitTicks());
            SableShipFlight.setOrbitalTargetResolver(OrbitalRendezvous::resolve);
            SableShipFlight.setSunlightResolver(OrbitalSunlight::forFlight);
            SableShipFlight.setProbeControlRequest(RemoteControlSession::startFromHull);
            SableShipFlight.setRemotePilotReturn(RemoteControlSession::returnFromWreck);
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
        registrar.optional().versioned("4").playToClient(StarSystemSnapshot.TYPE, StarSystemSnapshot.CODEC,
                (payload, context) -> ClientOrbitalState.receiveSystem(payload.system()));
        registrar.optional().playToClient(TrajectoryUpdate.TYPE, TrajectoryUpdate.CODEC,
                (payload, context) -> ClientOrbitalState.receiveTrajectory(payload.sample()));
        registrar.optional().playToServer(ReturnHomeRequest.TYPE, ReturnHomeRequest.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                PlayerReturnHome.handleRequest(player);
            }
        });
        registrar.optional().playToServer(RemoveShip.TYPE, RemoveShip.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var server = player.serverLevel().getServer();
                var result = OrbitalSavedData.get(server).requestRemoval(server.registryAccess(), payload.id(), player,
                        Source.MAP, payload.confirm());
                if (NetworkRegistry.hasChannel(player.connection, RemoveShipFeedback.TYPE.id())) {
                    PacketDistributor.sendToPlayer(player, new RemoveShipFeedback(payload.id(), result.confirming(), result.message()));
                } else {
                    player.displayClientMessage(result.message(), true);
                }
            }
        });
        registrar.optional().playToClient(RemoveShipFeedback.TYPE, RemoveShipFeedback.CODEC,
                (payload, context) -> OrbitalMapClient.receiveRemoval(payload.id(), payload.confirming(), payload.message()));
        var names = registrar.optional().versioned("1");
        names.playToServer(RenameShip.TYPE, RenameShip.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var result = renameShip(player, payload);
                if (NetworkRegistry.hasChannel(player.connection, RenameFeedback.TYPE.id())) {
                    PacketDistributor.sendToPlayer(player, new RenameFeedback(payload.id(), result));
                } else {
                    player.displayClientMessage(result.message(), true);
                }
            }
        });
        names.playToClient(RenameFeedback.TYPE, RenameFeedback.CODEC,
                (payload, context) -> OrbitalMapClient.receiveRename(payload.id(), payload.result()));
        names.playToClient(ShipNameUpdate.TYPE, ShipNameUpdate.CODEC, (payload, context) -> {
            if (payload.contacts()) {
                OrbitalRegionClient.receiveNames(payload.names());
            } else {
                ClientOrbitalState.receiveShipNames(payload.names());
            }
        });
        registrar.playToClient(Clock.TYPE, Clock.CODEC,
                (payload, context) -> ClientOrbitalState.receiveClock(payload.orbitTicks()));
        registrar.optional().playToClient(WarpStatus.TYPE, WarpStatus.CODEC,
                (payload, context) -> OrbitalTimeWarpHud.receive(payload.rate(), payload.actual()));
        registrar.optional().playToServer(WarpShift.TYPE, WarpShift.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                OrbitalTimeWarp.changeRate(player, payload.faster() ? 1 : -1);
            }
        });
        registrar.versioned("4").playToClient(ShipUpdate.TYPE, ShipUpdate.CODEC,
                (payload, context) -> ClientOrbitalState.receiveShip(payload.id(), payload.ship()));
        registrar.versioned("4").playToClient(ManeuverFeedback.TYPE, ManeuverFeedback.CODEC,
                (payload, context) -> OrbitalMapClient.receiveResult(payload.id(), payload.result()));
        registrar.playToClient(RegionContacts.TYPE, RegionContacts.CODEC,
                (payload, context) -> OrbitalRegionClient.receiveContacts(payload));
        registrar.optional().playToClient(DockingPose.TYPE, DockingPose.CODEC,
                (payload, context) -> OrbitalRegionClient.receiveDockingPose(payload));
        registrar.playToServer(ManeuverCommand.TYPE, ManeuverCommand.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                handleCommand(player, payload);
            }
        });
    }

    public static void sendManeuver(UUID ship, Optional<ManeuverNode> node) {
        PacketDistributor.sendToServer(new ManeuverCommand(ship, node));
    }

    public static boolean supportsShipRemoval(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, RemoveShip.TYPE.id())
                && NetworkRegistry.hasChannel(connection, RemoveShipFeedback.TYPE.id());
    }

    public static void requestShipRemoval(UUID ship, boolean confirm) {
        PacketDistributor.sendToServer(new RemoveShip(ship, confirm));
    }

    public static boolean supportsShipRename(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, RenameShip.TYPE.id())
                && NetworkRegistry.hasChannel(connection, RenameFeedback.TYPE.id())
                && NetworkRegistry.hasChannel(connection, ShipNameUpdate.TYPE.id());
    }

    public static void requestShipRename(UUID ship, String name) {
        PacketDistributor.sendToServer(new RenameShip(ship, name));
    }

    private static RenameResult renameShip(ServerPlayer player, RenameShip request) {
        var validation = ShipNames.validate(request.name());
        if (validation.problem() != null) {
            return validation.problem() == ShipNames.Problem.TOO_LONG ? RenameResult.TOO_LONG : RenameResult.INVALID_TEXT;
        }
        String name = validation.name();
        var server = player.serverLevel().getServer();
        var data = OrbitalSavedData.get(server);
        var tracker = SHIP_TRACKERS.get(player.connection);
        boolean sable = ModList.get().isLoaded("sable");
        var space = sable ? server.getLevel(BlockSpaceProgram.ORBITAL_SPACE) : null;
        var region = space == null ? null : OrbitalRegion.get(server);
        var position = region == null || player.serverLevel() != space ? null : region.observerPosition(player, data);
        boolean showAll = OrbitalTimeWarp.isPrivateWorld(server);

        var stored = data.ship(request.id());
        if (stored != null) {
            boolean conicVisible = tracker != null && tracker.contains(request.id())
                    && interest(player, data, position, showAll).includes(stored);
            if (data.pendingDescent(request.id()) != null || !conicVisible && !seesNameContact(player, data, region, tracker,
                    request.id(), position, showAll, () -> data.system().absoluteState(stored.orbit(), data.orbitSeconds()))) {
                return RenameResult.MISSING;
            }
            if (!ShipRemoval.canManage(player, stored.ownerId())) {
                return RenameResult.FORBIDDEN;
            }
            data.renameShip(stored, name, server.registryAccess());
        } else {
            AssembledShipEntity live = sable ? SableShipFlight.carriedShip(player)
                    : player.getRootVehicle() instanceof AssembledShipEntity ship ? ship : null;
            if (live == null || !request.id().equals(live.getUUID())) {
                if (space == null || !(space.getEntity(request.id()) instanceof AssembledShipEntity contact)
                        || contact.activeFlight() == null || !seesNameContact(player, data, region, tracker, request.id(),
                                position, showAll, () -> region.absoluteShipState(contact, data))) {
                    return RenameResult.MISSING;
                }
                live = contact;
            }
            if (!live.mayRename(player)) {
                return RenameResult.FORBIDDEN;
            }
            live.setCustomName(name.isEmpty() ? null : Component.literal(name));
        }
        return name.isEmpty() ? RenameResult.CLEARED : RenameResult.UPDATED;
    }

    private static boolean seesNameContact(ServerPlayer player, OrbitalSavedData data, @Nullable OrbitalRegion region,
            @Nullable OrbitalShipTracker tracker, UUID id, @Nullable Vec3 position, boolean showAll,
            Supplier<@Nullable OrbitalState> state) {
        if (region == null || tracker == null || !tracker.containsContact(id)) {
            return false;
        }
        var observer = position;
        if (observer == null && RendezvousInput.available(player.connection)) {
            var sample = FlightTrajectory.sample(player, data, region);
            observer = sample == null ? null : sample.state().position();
        }
        var contact = observer == null ? null : state.get();
        return contact != null && inContactRange(contact, observer, showAll);
    }

    public static boolean supportsReturnHome(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, ReturnHomeRequest.TYPE.id());
    }

    public static void sendReturnHome() {
        PacketDistributor.sendToServer(ReturnHomeRequest.INSTANCE);
    }

    static boolean seesStoredShip(ServerPlayer player, UUID id) {
        var tracker = SHIP_TRACKERS.get(player.connection);
        return tracker != null && tracker.contains(id);
    }

    public static boolean requestWarpShift(ICommonPacketListener connection, boolean faster) {
        if (!NetworkRegistry.hasChannel(connection, WarpShift.TYPE.id())) {
            return false;
        }
        PacketDistributor.sendToServer(new WarpShift(faster));
        return true;
    }

    static void sendWarpStatus(MinecraftServer server, int rate, double actual) {
        var status = new WarpStatus(rate, actual);
        for (var player : server.getPlayerList().getPlayers()) {
            if (NetworkRegistry.hasChannel(player.connection, WarpStatus.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, status);
            }
        }
    }

    private static void handleCommand(ServerPlayer player, ManeuverCommand command) {
        var server = player.serverLevel().getServer();
        var result = mayCommandManeuver(player)
                ? OrbitalSavedData.get(server).commandManeuver(command.id(), command.node(), server.registryAccess())
                : ManeuverResult.FORBIDDEN;
        PacketDistributor.sendToPlayer(player, new ManeuverFeedback(command.id(), result));
    }

    private static boolean mayCommandManeuver(ServerPlayer player) {
        // Ownerless ships have no per-player access lists. Only the host or an operator may burn.
        return player.hasPermissions(2) || player.serverLevel().getServer().isSingleplayerOwner(player.getGameProfile());
    }

    private static void reportManeuverFailure(List<ServerPlayer> players, ManeuverFailure failure) {
        var reason = Component.translatable("map.blockspaceprogram.result." + failure.reason().name().toLowerCase(Locale.ROOT));
        var message = Component.translatable("map.blockspaceprogram.result.incomplete",
                failure.ship().toString().substring(0, 8), String.format(Locale.ROOT, "%.3f", failure.deltaV()), reason);
        for (var player : players) {
            if (player.getUUID().equals(failure.owner()) || mayCommandManeuver(player)) {
                PacketDistributor.sendToPlayer(player, new ManeuverFeedback(failure.ship(), failure.reason()));
                player.sendSystemMessage(message);
            }
        }
    }

    private static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(Level.OVERWORLD)) {
            // The overworld initialization flag has not yet been set for a new world.
            OrbitalSavedData.get(level.getServer());
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            OrbitalSavedData data = OrbitalSavedData.get(player.serverLevel().getServer());
            if (NetworkRegistry.hasChannel(player.connection, StarSystemSnapshot.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, new StarSystemSnapshot(data.system()));
            } else if (!List.copyOf(data.system().bodies()).equals(List.copyOf(OrbitalSystem.legacy().bodies()))) {
                player.connection.disconnect(Component.translatable("orbit.blockspaceprogram.star_system.update_client"));
                return;
            }
            PacketDistributor.sendToPlayer(player, new Clock(data.orbitTicks()));
            if (!RemoteControlSession.recoverOnLogin(player)) {
                if (ModList.get().isLoaded("sable")) OrbitalRegion.get(player.serverLevel().getServer()).onLogin(player, data);
                else OrbitalRegion.configurePlayer(player, OrbitalRegion.inSpace(player));
            }
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SHIP_TRACKERS.remove(player.connection);
            LIVE_TRAJECTORIES.remove(player.connection);
            var server = player.serverLevel().getServer();
            if (server.isSingleplayerOwner(player.getGameProfile())) {
                OrbitalSavedData.get(server).timeWarp().closeSession(server);
            }
            if (RemoteControlSession.active(player)) {
                RemoteControlSession.detach(player);
            } else if (ModList.get().isLoaded("sable") && OrbitalRegion.inSpace(player)) {
                OrbitalRegion.get(server).onLogout(player, OrbitalSavedData.get(server));
            }
        }
    }

    private static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            OrbitalRegion.configurePlayer(player, event.getTo().equals(BlockSpaceProgram.ORBITAL_SPACE));
        }
    }

    private static void onStarted(ServerStartedEvent event) {
        var server = event.getServer();
        var data = OrbitalSavedData.get(server);
        for (var body : data.system().bodies()) {
            if (body.dimension() != null && server.getLevel(ResourceKey.create(Registries.DIMENSION, body.dimension())) == null) {
                LOGGER.warn("Celestial body {} has no loaded dimension {}", body.id(), body.dimension());
            }
        }
        data.removeExpiredDebris(server.overworld().getGameTime(), ShipServerConfig.debrisLifetimeTicks());
        OrbitalTimeWarp.restoreOnReopen(server);
    }

    private static void onStopping(ServerStoppingEvent event) {
        var server = event.getServer();
        if (server.overworld() == null) {
            return;
        }
        var data = OrbitalSavedData.get(server);
        data.timeWarp().closeSession(server);
        var space = ModList.get().isLoaded("sable") ? server.getLevel(BlockSpaceProgram.ORBITAL_SPACE) : null;
        if (space != null) {
            OrbitalRegion.get(server).onStopping(space, data);
        }
    }

    private static void beforeServerTick(ServerTickEvent.Pre event) {
        var server = event.getServer();
        if (server.isSingleplayer()) {
            OrbitalSavedData.get(server).timeWarp().checkSession(server);
        }
    }

    private static void afterServerTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        OrbitalSavedData data = OrbitalSavedData.get(server);
        long gameTime = server.overworld().getGameTime();
        if (gameTime % OrbitalSavedData.TICKS_PER_SECOND == 0) {
            data.removeExpiredDebris(gameTime, ShipServerConfig.debrisLifetimeTicks());
        }
        var warp = data.timeWarp();
        warp.checkSession(server);
        boolean sable = ModList.get().isLoaded("sable");
        var space = sable ? server.getLevel(BlockSpaceProgram.ORBITAL_SPACE) : null;
        var region = space == null ? null : OrbitalRegion.get(server);
        double previousSeconds = data.orbitSeconds();
        var frozenLevel = warp.frozenLevel();
        Map<ResourceLocation, Double> descentRadii = sable ? ShipOrbitHandoff.descentRadii(server, data.system()) : Map.of();
        int step = warp.nextStep(server, data, descentRadii);
        boolean warped = step > 1;
        // Run listeners after committing the orbital updates and leaving the active-ship iterator.
        var advance = data.advanceTicks(server.registryAccess(), step, descentRadii);
        if (sable && frozenLevel != null && step > 0) {
            SableShipFlight.chargePausedPhysics(frozenLevel, previousSeconds, data.orbitSeconds());
        }
        for (var crossing : advance.crossings()) {
            NeoForge.EVENT_BUS.post(crossing);
            OrbitalMilestones.soiChanged(data, crossing);
        }
        for (var id : advance.starImpacts()) {
            // An SOI listener can replace the ship's orbit and invalidate the crossing.
            if (data.pendingDescent(id) == null) continue;
            var removal = data.requestRemoval(server.registryAccess(), id, null, Source.STAR, false);
            if (!removal.removed() && data.pendingDescent(id) != null) {
                // Stars have no level to retry a descent in. Resume propagation after a veto.
                data.put(data.ship(id));
            }
        }
        if (sable) {
            ShipOrbitHandoff.tick(server, data, previousSeconds, warped, descentRadii);
        }
        warp.sampleClock(server, data.orbitTicks());
        var changes = data.takeChanges();
        OrbitalMilestones.onStoredChange(data, changes);
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return;
        }
        advance.failures().forEach(failure -> reportManeuverFailure(players, failure));
        if (warped || data.orbitTicks() % OrbitalSavedData.TICKS_PER_SECOND == 0) {
            PacketDistributor.sendToAllPlayers(new Clock(data.orbitTicks()));
        }

        boolean showAll = OrbitalTimeWarp.isPrivateWorld(server);
        List<Contact> contacts = null;
        if (region != null && (warped || data.orbitTicks() % OrbitalRegion.CONTACT_INTERVAL == 0)
                && (!space.players().isEmpty() || players.stream().anyMatch(player ->
                        player.getVehicle() instanceof AssembledShipEntity && RendezvousInput.available(player.connection)))) {
            contacts = new ArrayList<>(region.contacts(data));
            for (var ship : data.ships()) {
                if (data.pendingDescent(ship.id()) == null) {
                    contacts.add(new Contact(ship.id(), data.system().absoluteState(ship.orbit(), data.orbitSeconds())));
                }
            }
        }
        boolean sendTrajectories = sable && server.getTickCount() % TRAJECTORY_INTERVAL == 0;
        var updates = new HashMap<UUID, ShipUpdate>();
        var nameCache = new HashMap<UUID, String>();
        var dockingPoses = new HashMap<UUID, Optional<DockingPose>>();
        for (ServerPlayer player : players) {
            var position = region == null || player.serverLevel() != space ? null : region.observerPosition(player, data);
            var interest = interest(player, data, position, showAll);
            var tracker = SHIP_TRACKERS.computeIfAbsent(player.connection, connection -> new OrbitalShipTracker());
            boolean sendNames = NetworkRegistry.hasChannel(player.connection, ShipNameUpdate.TYPE.id());
            var nameUpdates = new ArrayList<Name>();
            tracker.sync(data, interest, changes, (id, ship) -> {
                var update = ship == null ? new ShipUpdate(id, Optional.empty())
                        : updates.computeIfAbsent(id, key -> new ShipUpdate(key,
                                Optional.of(OrbitalShipView.of(ship, server.registryAccess()))));
                PacketDistributor.sendToPlayer(player, update);
                if (sendNames) {
                    var name = ship == null ? null : nameCache.computeIfAbsent(id, key -> ship.customName(server.registryAccess()));
                    tracker.updateStoredName(id, name, nameUpdates);
                }
            });
            sendShipNames(player, false, nameUpdates);
            boolean sendTrajectory = sendTrajectories && NetworkRegistry.hasChannel(player.connection, TrajectoryUpdate.TYPE.id());
            var sample = sendTrajectory || contacts != null && position == null && RendezvousInput.available(player.connection)
                    ? FlightTrajectory.sample(player, data, region) : null;
            var observation = position == null && sample != null ? sample.state().position() : position;
            if (contacts != null && observation != null) {
                var nearby = showAll ? contacts : contacts.stream()
                        .filter(contact -> inContactRange(contact.state(), observation, false)).toList();
                PacketDistributor.sendToPlayer(player, new RegionContacts(data.orbitTicks(), nearby));
                if (sendNames) {
                    var names = new HashMap<UUID, String>();
                    for (var contact : nearby) {
                        names.put(contact.id(), nameCache.computeIfAbsent(contact.id(), id -> contactName(data, space, id)));
                    }
                    sendShipNames(player, true, tracker.updateContactNames(names));
                }
                if (player.getVehicle() instanceof AssembledShipEntity own && !own.dockingPorts().isEmpty()
                        && NetworkRegistry.hasChannel(player.connection, DockingPose.TYPE.id())) {
                    sendDockingPoses(player, own, data, space, region, observation, nearby, dockingPoses);
                }
            }
            if (sendTrajectory) {
                if (sample != null) {
                    LIVE_TRAJECTORIES.add(player.connection);
                    PacketDistributor.sendToPlayer(player, new TrajectoryUpdate(Optional.of(sample)));
                } else if (LIVE_TRAJECTORIES.remove(player.connection)) {
                    PacketDistributor.sendToPlayer(player, new TrajectoryUpdate(Optional.empty()));
                }
            }
        }
    }

    private static OrbitalShipTracker.Interest interest(ServerPlayer player, OrbitalSavedData data,
            @Nullable Vec3 position, boolean showAll) {
        var center = position == null ? data.system().bodyInDimension(player.level().dimension().location())
                : data.system().centerAt(position, data.orbitSeconds());
        return new OrbitalShipTracker.Interest(player.getUUID(), center == null ? null : center.id(), showAll);
    }

    private static boolean inContactRange(OrbitalState contact, Vec3 observer, boolean showAll) {
        return showAll || contact.position().distanceToSqr(observer) <= OrbitalRegion.CONTACT_RANGE * OrbitalRegion.CONTACT_RANGE;
    }

    private static String contactName(OrbitalSavedData data, ServerLevel space, UUID id) {
        var stored = data.flyingShip(id);
        if (stored != null) {
            return stored.customName(space.registryAccess());
        }
        return space.getEntity(id) instanceof AssembledShipEntity ship ? ShipNames.customName(ship.getCustomName()) : "";
    }

    private static void sendShipNames(ServerPlayer player, boolean contacts, List<Name> names) {
        int batch = ShipNameNetworking.BATCH_SIZE;
        for (int i = 0; i < names.size(); i += batch) {
            PacketDistributor.sendToPlayer(player, new ShipNameUpdate(contacts, names.subList(i, Math.min(i + batch, names.size()))));
        }
    }

    private static void sendDockingPoses(ServerPlayer player, AssembledShipEntity own, OrbitalSavedData data,
            ServerLevel space, OrbitalRegion region, Vec3 observation, List<Contact> nearby,
            Map<UUID, Optional<DockingPose>> dockingPoses) {
        var ownState = own.level() == space ? region.absoluteShipState(own, data) : null;
        Vec3 center = ownState == null ? observation : ownState.position();
        for (var contact : nearby) {
            if (!contact.id().equals(own.getUUID()) && contact.state().position().distanceToSqr(center)
                    <= ShipDocking.READING_RANGE * ShipDocking.READING_RANGE) {
                dockingPoses.computeIfAbsent(contact.id(), id -> Optional.ofNullable(OrbitalRendezvous.dockingPose(data, space, id)))
                        .ifPresent(pose -> PacketDistributor.sendToPlayer(player, pose));
            }
        }
    }

    public record Contact(UUID id, OrbitalState state) {
        private static final StreamCodec<ByteBuf, Vec3> VECTOR_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Vec3::x,
                ByteBufCodecs.DOUBLE, Vec3::y,
                ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        private static final StreamCodec<ByteBuf, OrbitalState> STATE_CODEC = StreamCodec.composite(
                VECTOR_CODEC, OrbitalState::position, VECTOR_CODEC, OrbitalState::velocity, OrbitalState::new);
        private static final StreamCodec<ByteBuf, Contact> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Contact::id, STATE_CODEC, Contact::state, Contact::new);
    }

    public record RegionContacts(long orbitTicks, List<Contact> ships) implements CustomPacketPayload {
        private static final Type<RegionContacts> TYPE = payloadType("orbital_region_contacts");
        private static final StreamCodec<ByteBuf, RegionContacts> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, RegionContacts::orbitTicks,
                Contact.CODEC.apply(ByteBufCodecs.list()), RegionContacts::ships, RegionContacts::new);

        @Override
        public Type<RegionContacts> type() {
            return TYPE;
        }
    }

    /** Port geometry for contacts whose Sable plot is unavailable to the observer. */
    public record DockingPose(long orbitTicks, UUID id, boolean piloted, Quaterniond orientation, Vec3 angularVelocity,
                              PortLayout layout) implements CustomPacketPayload {
        private static final Type<DockingPose> TYPE = payloadType("orbital_docking_pose");
        private static final StreamCodec<FriendlyByteBuf, Port> PORT_CODEC = StreamCodec.of((buf, port) -> {
            buf.writeVarInt(port.key().node());
            buf.writeVarInt(port.key().marker());
            Contact.VECTOR_CODEC.encode(buf, port.center());
            buf.writeEnum(port.normal());
            buf.writeEnum(port.tangent());
            buf.writeVarInt(port.size());
            buf.writeNullable(port.mount(), (out, mount) -> {
                Contact.VECTOR_CODEC.encode(out, mount.center());
                out.writeDouble(mount.rotation().x());
                out.writeDouble(mount.rotation().y());
                out.writeDouble(mount.rotation().z());
                out.writeDouble(mount.rotation().w());
                Contact.VECTOR_CODEC.encode(out, mount.velocity());
            });
        }, buf -> {
            int node = buf.readVarInt();
            int marker = buf.readVarInt();
            var center = Contact.VECTOR_CODEC.decode(buf);
            var normal = buf.readEnum(Direction.class);
            var tangent = buf.readEnum(Direction.class);
            int size = buf.readVarInt();
            var mount = buf.readNullable(in -> new Mount(Contact.VECTOR_CODEC.decode(in),
                    new Quaterniond(in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble()),
                    Contact.VECTOR_CODEC.decode(in)));
            return new Port(new ShipDesign.Endpoint(node, marker, normal, center), center, normal, tangent, size, mount);
        });
        private static final StreamCodec<FriendlyByteBuf, List<Port>> PORTS_CODEC = PORT_CODEC.apply(
                ByteBufCodecs.list(ShipDesign.MAX_FLIGHT_LAYOUT_BYTES / 24));
        private static final StreamCodec<FriendlyByteBuf, DockingPose> CODEC = StreamCodec.of((buf, pose) -> {
            buf.writeVarLong(pose.orbitTicks);
            buf.writeUUID(pose.id);
            buf.writeBoolean(pose.piloted);
            buf.writeDouble(pose.orientation.x);
            buf.writeDouble(pose.orientation.y);
            buf.writeDouble(pose.orientation.z);
            buf.writeDouble(pose.orientation.w);
            Contact.VECTOR_CODEC.encode(buf, pose.angularVelocity);
            buf.writeDouble(pose.layout.mass());
            buf.writeBoolean(pose.layout.hull());
            Contact.VECTOR_CODEC.encode(buf, pose.layout.localCenter());
            PORTS_CODEC.encode(buf, pose.layout.ports());
        }, buf -> new DockingPose(buf.readVarLong(), buf.readUUID(), buf.readBoolean(),
                new Quaterniond(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble()),
                Contact.VECTOR_CODEC.decode(buf), new PortLayout(buf.readDouble(), buf.readBoolean(),
                        Contact.VECTOR_CODEC.decode(buf), PORTS_CODEC.decode(buf))));

        public Craft inFrame(Vec3 center, Vec3 velocity, Quaterniondc inertialToFrame, double elapsed) {
            var pose = new Quaterniond(orientation);
            double speed = angularVelocity.length();
            if (speed > 0 && elapsed > 0) {
                pose.premul(new Quaterniond().rotateAxis(speed * elapsed, angularVelocity.x, angularVelocity.y, angularVelocity.z));
            }
            pose.premul(inertialToFrame).normalize();
            var localCenter = layout.localCenter();
            var arm = pose.transform(new Vector3d(localCenter.x, localCenter.y, localCenter.z));
            var angular = inertialToFrame.transform(new Vector3d(angularVelocity.x, angularVelocity.y, angularVelocity.z));
            return new Craft(id, piloted, layout.mass(), layout.hull(), center, center.subtract(arm.x, arm.y, arm.z),
                    velocity, new Vec3(angular.x, angular.y, angular.z), pose, layout.ports());
        }

        @Override
        public Type<DockingPose> type() {
            return TYPE;
        }
    }

    record TrajectoryUpdate(Optional<FlightTrajectory> sample) implements CustomPacketPayload {
        private static final Type<TrajectoryUpdate> TYPE = payloadType("flight_trajectory");
        private static final StreamCodec<ByteBuf, FlightTrajectory> SAMPLE_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FlightTrajectory::ship,
                ResourceLocation.STREAM_CODEC, FlightTrajectory::center,
                ByteBufCodecs.VAR_LONG, FlightTrajectory::orbitTicks,
                Contact.STATE_CODEC, FlightTrajectory::state, FlightTrajectory::new);
        static final StreamCodec<ByteBuf, TrajectoryUpdate> CODEC =
                ByteBufCodecs.optional(SAMPLE_CODEC).map(TrajectoryUpdate::new, TrajectoryUpdate::sample);

        @Override
        public Type<TrajectoryUpdate> type() {
            return TYPE;
        }
    }

    record StarSystemSnapshot(OrbitalSystem system) implements CustomPacketPayload {
        static final Type<StarSystemSnapshot> TYPE = payloadType("orbital_star_system");
        static final StreamCodec<ByteBuf, StarSystemSnapshot> CODEC =
                ByteBufCodecs.fromCodec(CelestialBody.CODEC.listOf()).map(
                        bodies -> new StarSystemSnapshot(OrbitalSystem.fromBodies(bodies)),
                        snapshot -> List.copyOf(snapshot.system().bodies()));

        @Override
        public Type<StarSystemSnapshot> type() {
            return TYPE;
        }
    }

    record Clock(long orbitTicks) implements CustomPacketPayload {
        static final Type<Clock> TYPE = payloadType("orbital_clock");
        static final StreamCodec<ByteBuf, Clock> CODEC = ByteBufCodecs.VAR_LONG.map(Clock::new, Clock::orbitTicks);

        @Override
        public Type<Clock> type() {
            return TYPE;
        }
    }

    record WarpStatus(int rate, double actual) implements CustomPacketPayload {
        static final Type<WarpStatus> TYPE = payloadType("orbital_warp_status");
        static final StreamCodec<ByteBuf, WarpStatus> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WarpStatus::rate,
                ByteBufCodecs.DOUBLE, WarpStatus::actual, WarpStatus::new);

        @Override
        public Type<WarpStatus> type() {
            return TYPE;
        }
    }

    private record WarpShift(boolean faster) implements CustomPacketPayload {
        private static final Type<WarpShift> TYPE = payloadType("orbital_warp_shift");
        private static final StreamCodec<ByteBuf, WarpShift> CODEC =
                ByteBufCodecs.BOOL.map(WarpShift::new, WarpShift::faster);

        @Override
        public Type<WarpShift> type() {
            return TYPE;
        }
    }

    record ShipUpdate(UUID id, Optional<OrbitalShipView> ship) implements CustomPacketPayload {
        static final Type<ShipUpdate> TYPE = payloadType("orbital_ship");
        static final StreamCodec<ByteBuf, ShipUpdate> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ShipUpdate::id,
                ByteBufCodecs.optional(OrbitalShipView.STREAM_CODEC), ShipUpdate::ship,
                ShipUpdate::new);

        @Override
        public Type<ShipUpdate> type() {
            return TYPE;
        }
    }

    private record RemoveShip(UUID id, boolean confirm) implements CustomPacketPayload {
        private static final Type<RemoveShip> TYPE = payloadType("orbital_ship_remove");
        private static final StreamCodec<ByteBuf, RemoveShip> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RemoveShip::id, ByteBufCodecs.BOOL, RemoveShip::confirm, RemoveShip::new);

        @Override
        public Type<RemoveShip> type() {
            return TYPE;
        }
    }

    private record RemoveShipFeedback(UUID id, boolean confirming, Component message) implements CustomPacketPayload {
        private static final Type<RemoveShipFeedback> TYPE = payloadType("orbital_ship_remove_feedback");
        private static final StreamCodec<RegistryFriendlyByteBuf, RemoveShipFeedback> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RemoveShipFeedback::id, ByteBufCodecs.BOOL, RemoveShipFeedback::confirming,
                ComponentSerialization.TRUSTED_STREAM_CODEC, RemoveShipFeedback::message, RemoveShipFeedback::new);

        @Override
        public Type<RemoveShipFeedback> type() {
            return TYPE;
        }
    }

    public enum RenameResult {
        UPDATED, CLEARED, MISSING, FORBIDDEN, INVALID_TEXT, TOO_LONG;

        public boolean success() {
            return this == UPDATED || this == CLEARED;
        }

        public Component message() {
            return Component.translatable("ship_name.blockspaceprogram." + name().toLowerCase(Locale.ROOT),
                    ShipNames.MAX_CODE_POINTS);
        }
    }

    record RenameShip(UUID id, String name) implements CustomPacketPayload {
        static final Type<RenameShip> TYPE = payloadType("orbital_ship_rename");
        static final StreamCodec<ByteBuf, RenameShip> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, RenameShip::id,
                ByteBufCodecs.stringUtf8(ShipNames.MAX_INPUT_LENGTH), RenameShip::name, RenameShip::new);

        @Override
        public Type<RenameShip> type() {
            return TYPE;
        }
    }

    private record RenameFeedback(UUID id, RenameResult result) implements CustomPacketPayload {
        private static final Type<RenameFeedback> TYPE = payloadType("orbital_ship_rename_feedback");
        private static final StreamCodec<FriendlyByteBuf, RenameFeedback> CODEC = StreamCodec.of((buf, feedback) -> {
            buf.writeUUID(feedback.id());
            buf.writeEnum(feedback.result());
        }, buf -> new RenameFeedback(buf.readUUID(), buf.readEnum(RenameResult.class)));

        @Override
        public Type<RenameFeedback> type() {
            return TYPE;
        }
    }

    record ShipNameUpdate(boolean contacts, List<Name> names) implements CustomPacketPayload {
        static final Type<ShipNameUpdate> TYPE = payloadType("orbital_ship_names");
        static final StreamCodec<ByteBuf, ShipNameUpdate> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ShipNameUpdate::contacts, ShipNameNetworking.NAMES, ShipNameUpdate::names, ShipNameUpdate::new);

        @Override
        public Type<ShipNameUpdate> type() {
            return TYPE;
        }
    }

    private record ManeuverCommand(UUID id, Optional<ManeuverNode> node) implements CustomPacketPayload {
        private static final Type<ManeuverCommand> TYPE = payloadType("orbital_maneuver");
        private static final StreamCodec<ByteBuf, ManeuverCommand> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ManeuverCommand::id,
                ByteBufCodecs.optional(ManeuverNode.STREAM_CODEC), ManeuverCommand::node, ManeuverCommand::new);

        @Override
        public Type<ManeuverCommand> type() {
            return TYPE;
        }
    }

    private record ManeuverFeedback(UUID id, ManeuverResult result) implements CustomPacketPayload {
        private static final Type<ManeuverFeedback> TYPE = payloadType("orbital_maneuver_feedback");
        private static final StreamCodec<ByteBuf, ManeuverResult> RESULT_CODEC =
                ByteBufCodecs.VAR_INT.map(index -> ManeuverResult.values()[index], ManeuverResult::ordinal);
        private static final StreamCodec<ByteBuf, ManeuverFeedback> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ManeuverFeedback::id, RESULT_CODEC, ManeuverFeedback::result, ManeuverFeedback::new);

        @Override
        public Type<ManeuverFeedback> type() {
            return TYPE;
        }
    }

    private record ReturnHomeRequest() implements CustomPacketPayload {
        private static final Type<ReturnHomeRequest> TYPE = payloadType("return_home");
        private static final ReturnHomeRequest INSTANCE = new ReturnHomeRequest();
        private static final StreamCodec<ByteBuf, ReturnHomeRequest> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<ReturnHomeRequest> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, path));
    }
}
