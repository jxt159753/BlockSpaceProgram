package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.ClientManeuver;
import io.github.jxt159753.blockspaceprogram.client.FlightCaptionClient;
import io.github.jxt159753.blockspaceprogram.client.ClientRendezvous;
import io.github.jxt159753.blockspaceprogram.client.HandoffTransition;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import io.github.jxt159753.blockspaceprogram.client.SeatedPlayerRotation;
import io.github.jxt159753.blockspaceprogram.client.ShipExplosionEffects;
import io.github.jxt159753.blockspaceprogram.client.ShipFlightClient;
import io.github.jxt159753.blockspaceprogram.client.ShipWrenchClient;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AssemblyNetworking {
    private static final StreamCodec<FriendlyByteBuf, Map<BlockPos, Axis>> FAIRING_SEAMS_CODEC = ByteBufCodecs.map(
            HashMap::new, BlockPos.STREAM_CODEC,
            StreamCodec.of((FriendlyByteBuf buffer, Axis axis) -> buffer.writeEnum(axis), buffer -> buffer.readEnum(Axis.class)),
            ShipDesign.MAX_HULL_NODES);
    private static final StreamCodec<FriendlyByteBuf, Map<Integer, Interstage.Status>> INTERSTAGES_CODEC = ByteBufCodecs.map(
            HashMap::new, ByteBufCodecs.VAR_INT, StreamCodec.of(
                    (FriendlyByteBuf buffer, Interstage.Status status) -> buffer.writeEnum(status),
                    buffer -> buffer.readEnum(Interstage.Status.class)), ShipDesign.MAX_ASSEMBLY_NODE_LINKS);
    private static final StreamCodec<FriendlyByteBuf, Map<Integer, BlockPos>> INTERSTAGE_FALLBACKS_CODEC = ByteBufCodecs.map(
            HashMap::new, ByteBufCodecs.VAR_INT, BlockPos.STREAM_CODEC, ShipDesign.MAX_ASSEMBLY_NODE_LINKS);

    private AssemblyNetworking() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        BlueprintNetworking.register(event);
        var registrar = event.registrar("2");
        registrar.optional().versioned("3").playToServer(RendezvousInput.TYPE, RendezvousInput.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && player.getVehicle() instanceof AssembledShipEntity ship && ship.getId() == payload.shipId()) {
                ship.acceptRendezvousInput(player, payload);
            }
        });
        registrar.optional().playToClient(DockingLimits.TYPE, DockingLimits.CODEC,
                (payload, context) -> ClientRendezvous.receiveLimits(payload));
        registrar.optional().playToClient(SoftCaptureLimits.TYPE, SoftCaptureLimits.CODEC,
                (payload, context) -> ClientRendezvous.receiveSoftCaptureLimits(payload.limits()));
        registrar.optional().executesOn(HandlerThread.NETWORK).playBidirectional(RendezvousPing.TYPE, RendezvousPing.CODEC,
                (payload, context) -> {
                    if (context.flow() == PacketFlow.SERVERBOUND) {
                        long received = System.nanoTime();
                        context.enqueueWork(() -> {
                            if (!ModList.get().isLoaded("sable") || !(context.player() instanceof ServerPlayer player)
                                    || !(player.getVehicle() instanceof AssembledShipEntity ship)) {
                                return;
                            }
                            var flight = ship.activeFlight();
                            if (flight == null) {
                                return;
                            }
                            var response = flight.rendezvousClock();
                            context.reply(new RendezvousPing(payload.sentNanos(), System.nanoTime() - received,
                                    response.tick(), response.tickRate()));
                        });
                    } else {
                        ClientRendezvous.receivePing(payload);
                    }
                });
        registrar.optional().playToServer(ManeuverGuidance.TYPE, ManeuverGuidance.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && player.getVehicle() instanceof AssembledShipEntity ship && ship.getId() == payload.shipId()) {
                var guidance = payload.guidance().orElse(null);
                if (guidance == null || guidance.valid()) {
                    ship.acceptManeuverGuidance(player, guidance);
                }
            }
        });
        registrar.optional().versioned("2").playToClient(ManeuverStatus.TYPE, ManeuverStatus.CODEC,
                (payload, context) -> ClientManeuver.receiveStatus(payload));
        registrar.optional().playToClient(Handoff.TYPE, Handoff.CODEC, (payload, context) -> {
            ShipFlightClient.closeModeWheel(payload.ship());
            SeatedPlayerRotation.captureHandoff(payload);
            HandoffTransition.receive(payload);
        });
        registrar.optional().playToClient(LiveHandoff.TYPE, LiveHandoff.CODEC, (payload, context) -> {
            ShipFlightClient.closeModeWheel(payload.marker().ship());
            SeatedPlayerRotation.captureHandoff(payload.marker());
            if (!LiveShipHandoff.receive(payload)) {
                HandoffTransition.receive(payload.marker());
            }
        });
        registrar.optional().playToClient(ShipExplosion.TYPE, ShipExplosion.CODEC,
                (payload, context) -> ShipExplosionEffects.receive(payload, false));
        registrar.optional().playToClient(OnboardShipExplosion.TYPE, OnboardShipExplosion.CODEC,
                (payload, context) -> ShipExplosionEffects.receive(payload.explosion(), true));
        registrar.optional().playToClient(FlightCaption.TYPE, FlightCaption.CODEC,
                (payload, context) -> FlightCaptionClient.receive(payload.caption()));
        registrar.optional().playToClient(TankMaterial.TYPE, TankMaterial.CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof AssemblyMenu menu && menu.containerId == payload.container()) {
                menu.receiveTankMaterial(payload.material());
            }
        });
        registrar.optional().playToServer(GenerateTank.TYPE, GenerateTank.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof AssemblyMenu menu
                    && menu.containerId == payload.container() && !menu.isWorldAssembly() && !menu.readOnly()
                    && menu.stillValid(player)) {
                menu.generateTank(player, payload);
            }
        });
        registrar.optional().versioned("3").playToServer(UpdateWrench.TYPE, UpdateWrench.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && !AssembledShipEntity.isAtProbeControls(player)) {
                payload.apply(player);
            }
        });
        registrar.optional().playToClient(WrenchCarryState.TYPE, WrenchCarryState.CODEC,
                (payload, context) -> ShipWrenchClient.receiveCarry(payload));
        registrar.optional().playToServer(WrenchCarryTarget.TYPE, WrenchCarryTarget.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && ModList.get().isLoaded("sable")
                    && !AssembledShipEntity.isAtProbeControls(player)) {
                SableShipFlight.updateWrenchCarry(player, payload);
            }
        });
        registrar.playToServer(Place.TYPE, Place.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AssemblyMenu menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.place(player, payload);
                }
            }
        });
        registrar.playToServer(Edit.TYPE, Edit.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AssemblyMenu menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.edit(player, payload);
                }
            }
        });
        registrar.optional().playToServer(HullEdit.TYPE, HullEdit.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.editHull(player, payload.slot(), payload.request());
                }
            }
        });
        registrar.optional().playToServer(BlueprintInsert.TYPE, BlueprintInsert.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.insertBlueprint(player, payload.slot(), payload.request());
                }
            }
        });
        registrar.optional().versioned("3").playToClient(TableState.TYPE, TableState.CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof AssemblyMenu menu
                    && menu.containerId == payload.state().container() && !menu.isWorldAssembly()) {
                menu.receive(payload);
            }
        });
        registrar.optional().playToServer(Clear.TYPE, Clear.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AssemblyMenu menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.clear(player);
                }
            }
        });
        registrar.optional().playToServer(ConfirmHull.TYPE, ConfirmHull.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AssemblyMenu menu = activeMenu(player, payload.container(), payload.revision());
                if (menu != null) {
                    menu.confirmHull(player, payload);
                }
            }
        });
        registrar.optional().playToServer(ToggleFairing.TYPE, ToggleFairing.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var request = payload.confirmation();
                AssemblyMenu menu = activeMenu(player, request.container(), request.revision());
                if (menu != null) {
                    menu.toggleFairing(player, payload.fairing(), request);
                }
            }
        });
        registrar.optional().playToServer(ToggleInterstage.TYPE, ToggleInterstage.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                var request = payload.confirmation();
                AssemblyMenu menu = activeMenu(player, request.container(), request.revision());
                if (menu != null) {
                    menu.toggleInterstage(player, payload.link(), request);
                }
            }
        });
        registrar.versioned("2").playToServer(WorldPlace.TYPE, WorldPlace.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player
                    && !AssembledShipEntity.isAtProbeControls(player)
                    && player.serverLevel().getEntity(payload.target()) instanceof PlacedPartEntity part) {
                WorldPartPlacement.placeAttached(player, part, payload.hand(), payload.hit(), payload.options());
            }
        });
        registrar.versioned("5").playToClient(State.TYPE, State.CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof AssemblyMenu menu && menu.containerId == payload.container()) {
                menu.receive(payload);
            }
        });
        registrar.optional().playToClient(History.TYPE, History.CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof AssemblyMenu menu && menu.containerId == payload.container()) {
                menu.receive(payload);
            }
        });
    }

    @Nullable
    private static AssemblyMenu activeMenu(ServerPlayer player, int container, int revision) {
        return player.containerMenu instanceof AssemblyMenu menu && menu.containerId == container
                && menu.accepts(player, revision) ? menu : null;
    }

    public static void syncTankMaterial(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(player -> {
            if (player.containerMenu instanceof AssemblyMenu menu && !menu.isWorldAssembly()) {
                menu.cancelShare();
                sendTankMaterial(player, menu.containerId);
            }
        });
    }

    public static void syncDockingLimits(OnDatapackSyncEvent event) {
        if (!ShipServerConfig.SPEC.isLoaded()) {
            return;
        }
        var configured = ShipServerConfig.dockingLimits();
        var soft = ModList.get().isLoaded("sable") ? ShipServerConfig.softCaptureLimits(configured) : null;
        var limits = DockingLimits.from(configured);
        var softLimits = new SoftCaptureLimits(soft == null ? limits : DockingLimits.from(soft));
        event.getRelevantPlayers().forEach(player -> {
            if (NetworkRegistry.hasChannel(player.connection, DockingLimits.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, limits);
            }
            if (NetworkRegistry.hasChannel(player.connection, SoftCaptureLimits.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, softLimits);
            }
        });
    }

    static void sendTankMaterial(ServerPlayer player, int container) {
        if (NetworkRegistry.hasChannel(player.connection, TankMaterial.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new TankMaterial(container, ShellMaterial.get(ShellMaterial.Kind.TANK)));
        }
    }

    private record TankMaterial(int container, ShellMaterial material) implements CustomPacketPayload {
        private static final Type<TankMaterial> TYPE = payloadType("procedural_tank_material");
        private static final StreamCodec<FriendlyByteBuf, TankMaterial> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            var material = payload.material();
            buffer.writeDouble(material.surfaceDensity());
            buffer.writeDouble(material.volumeDensity());
            buffer.writeDouble(material.heatResistance());
            buffer.writeDouble(material.dragCoefficient());
            buffer.writeDouble(material.fuelDensity());
        }, buffer -> new TankMaterial(buffer.readVarInt(), new ShellMaterial(buffer.readDouble(), buffer.readDouble(),
                buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                ShellMaterial.get(ShellMaterial.Kind.TANK).impactResistance())));

        @Override
        public Type<TankMaterial> type() {
            return TYPE;
        }
    }

    public record GenerateTank(int container, int bottom, int top, int length, int color) implements CustomPacketPayload {
        public static final Type<GenerateTank> TYPE = payloadType("procedural_tank_generate");
        private static final StreamCodec<FriendlyByteBuf, GenerateTank> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GenerateTank::container, ByteBufCodecs.VAR_INT, GenerateTank::bottom,
                ByteBufCodecs.VAR_INT, GenerateTank::top, ByteBufCodecs.VAR_INT, GenerateTank::length,
                ByteBufCodecs.VAR_INT, GenerateTank::color, GenerateTank::new);

        @Override
        public Type<GenerateTank> type() {
            return TYPE;
        }
    }

    public static boolean supportsCarry(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, WrenchCarryState.TYPE.id())
                && NetworkRegistry.hasChannel(connection, WrenchCarryTarget.TYPE.id());
    }

    public record WrenchCarryState(UUID id, InteractionHand hand, float distance) implements CustomPacketPayload {
        public static final Type<WrenchCarryState> TYPE = payloadType("wrench_carry_state");
        private static final StreamCodec<FriendlyByteBuf, WrenchCarryState> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, WrenchCarryState::id,
                StreamCodec.of((buffer, hand) -> buffer.writeEnum(hand), buffer -> buffer.readEnum(InteractionHand.class)),
                WrenchCarryState::hand,
                ByteBufCodecs.FLOAT, WrenchCarryState::distance, WrenchCarryState::new);

        @Override
        public Type<WrenchCarryState> type() {
            return TYPE;
        }
    }

    public record WrenchCarryTarget(UUID id, float distance, float yawOffset) implements CustomPacketPayload {
        public static final Type<WrenchCarryTarget> TYPE = payloadType("wrench_carry_target");
        private static final StreamCodec<ByteBuf, WrenchCarryTarget> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, WrenchCarryTarget::id,
                ByteBufCodecs.FLOAT, WrenchCarryTarget::distance,
                ByteBufCodecs.FLOAT, WrenchCarryTarget::yawOffset, WrenchCarryTarget::new);

        @Override
        public Type<WrenchCarryTarget> type() {
            return TYPE;
        }
    }

    public record UpdateWrench(int hand, int mode, int scope, int color, int direction) implements CustomPacketPayload {
        public static final Type<UpdateWrench> TYPE = payloadType("update_ship_wrench");
        private static final StreamCodec<FriendlyByteBuf, UpdateWrench> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UpdateWrench::hand, ByteBufCodecs.VAR_INT, UpdateWrench::mode,
                ByteBufCodecs.VAR_INT, UpdateWrench::scope, ByteBufCodecs.VAR_INT, UpdateWrench::color,
                ByteBufCodecs.VAR_INT, UpdateWrench::direction, UpdateWrench::new);

        public UpdateWrench(InteractionHand hand, ShipWrenchSettings settings) {
            this(hand.ordinal(), settings.mode().ordinal(), settings.scope().ordinal(), settings.color().getId(),
                    settings.direction().ordinal());
        }

        private void apply(ServerPlayer player) {
            var hands = InteractionHand.values();
            if (hand < 0 || hand >= hands.length) {
                return;
            }
            var stack = player.getItemInHand(hands[hand]);
            var settings = ShipWrenchSettings.fromIds(mode, scope, color, direction);
            if (stack.is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) && settings != null
                    && (settings.mode() != ShipWrenchSettings.Mode.REFUEL || player.isCreative())) {
                stack.set(BlockSpaceProgram.SHIP_WRENCH_SETTINGS, settings);
                player.getInventory().setChanged();
            }
        }

        @Override
        public Type<UpdateWrench> type() {
            return TYPE;
        }
    }

    static void sendHandoff(ServerPlayer player, AssembledShipEntity destination, Quaterniondc rotation,
            boolean seated, @Nullable HandoffState state) {
        var marker = new Handoff(destination.level().dimension().location(), destination.getUUID(),
                destination.getId(), new Quaternionf(rotation), seated);
        if (state != null && NetworkRegistry.hasChannel(player.connection, LiveHandoff.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new LiveHandoff(marker, state));
        } else if (NetworkRegistry.hasChannel(player.connection, Handoff.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, marker);
        }
    }

    static void sendFlightCaption(AssembledShipEntity ship, String stage, Component caption) {
        for (var passenger : ship.getPassengers()) {
            if (passenger instanceof ServerPlayer player) sendFlightCaption(player, stage, caption);
        }
    }

    static void sendFlightCaption(ServerPlayer player, String stage, Component caption) {
        if (NetworkRegistry.hasChannel(player.connection, FlightCaption.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new FlightCaption(stage, caption));
        }
    }

    private record FlightCaption(String stage, Component caption) implements CustomPacketPayload {
        private static final Type<FlightCaption> TYPE = payloadType("flight_caption");
        private static final StreamCodec<RegistryFriendlyByteBuf, FlightCaption> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, FlightCaption::stage,
                ComponentSerialization.STREAM_CODEC, FlightCaption::caption, FlightCaption::new);

        @Override
        public Type<FlightCaption> type() {
            return TYPE;
        }
    }

    static void sendShipExplosion(ServerLevel level, ShipExplosion payload, Function<ServerPlayer, Vec3> worldPosition,
            Predicate<ServerPlayer> onboard) {
        var wrapping = WorldWrapping.in(level);
        double range = Math.max(128, 32 * payload.radius());
        for (var player : level.players()) {
            Vec3 listener = worldPosition.apply(player);
            Vec3 position = wrapping.nearestCopy(listener, payload.position());
            if (listener.distanceToSqr(position) > range * range) {
                continue;
            }
            var explosion = position == payload.position() ? payload
                    : new ShipExplosion(position, payload.strength(), payload.relativeDensity());
            if (onboard.test(player) && NetworkRegistry.hasChannel(player.connection, OnboardShipExplosion.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, new OnboardShipExplosion(explosion));
            } else if (NetworkRegistry.hasChannel(player.connection, ShipExplosion.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, explosion);
            }
        }
    }

    public record ShipExplosion(Vec3 position, float strength, float relativeDensity) implements CustomPacketPayload {
        private static final Type<ShipExplosion> TYPE = payloadType("ship_explosion");
        private static final StreamCodec<FriendlyByteBuf, ShipExplosion> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVec3(payload.position());
            buf.writeFloat(payload.strength());
            buf.writeFloat(payload.relativeDensity());
        }, buf -> new ShipExplosion(buf.readVec3(), buf.readFloat(), buf.readFloat()));

        public float radius() {
            return (float) Math.cbrt(strength);
        }

        @Override
        public Type<ShipExplosion> type() {
            return TYPE;
        }
    }

    // The same blast data, routed separately to passengers so the original payload stays compatible.
    private record OnboardShipExplosion(ShipExplosion explosion) implements CustomPacketPayload {
        private static final Type<OnboardShipExplosion> TYPE = payloadType("ship_explosion_onboard");
        private static final StreamCodec<FriendlyByteBuf, OnboardShipExplosion> CODEC =
                ShipExplosion.CODEC.map(OnboardShipExplosion::new, OnboardShipExplosion::explosion);

        @Override
        public Type<OnboardShipExplosion> type() {
            return TYPE;
        }
    }

    static void sendHistory(ServerPlayer player, int container, String undo, String redo) {
        if (NetworkRegistry.hasChannel(player.connection, History.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new History(container, undo, redo));
        }
    }

    static boolean supportsHullPreview(ServerPlayer player) {
        return NetworkRegistry.hasChannel(player.connection, ConfirmHull.TYPE.id());
    }

    public record Handoff(ResourceLocation target, UUID ship, int entityId, Quaternionf rotation, boolean seated)
            implements CustomPacketPayload {
        private static final Type<Handoff> TYPE = payloadType("flight_handoff");
        private static final StreamCodec<FriendlyByteBuf, Handoff> CODEC = StreamCodec.of((buf, handoff) -> {
            buf.writeResourceLocation(handoff.target);
            buf.writeUUID(handoff.ship);
            buf.writeVarInt(handoff.entityId);
            buf.writeQuaternion(handoff.rotation);
            buf.writeBoolean(handoff.seated);
        }, buf -> new Handoff(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                buf.readQuaternion(), buf.readBoolean()));

        @Override
        public Type<Handoff> type() {
            return TYPE;
        }
    }

    public record HandoffRegion(Vec3 origin, Tag reference) {
        private static final StreamCodec<FriendlyByteBuf, HandoffRegion> CODEC = StreamCodec.of((buffer, region) -> {
            buffer.writeVec3(region.origin());
            buffer.writeNbt(region.reference());
        }, buffer -> new HandoffRegion(buffer.readVec3(), buffer.readNbt()));
    }

    public record HandoffState(long orbitTicks, UUID plot, Vec3 sourceAnchor, Vec3 center, Vec3 anchor,
                               Quaternionf orientation, Vec3 velocity, Vec3 acceleration, Vec3 angularVelocity,
                               @Nullable HandoffRegion region, List<Double> jointPositions, List<UUID> childPlots) {
        public HandoffState {
            jointPositions = List.copyOf(jointPositions);
            childPlots = List.copyOf(childPlots);
            if (childPlots.size() != jointPositions.size()) throw new IllegalArgumentException("Incomplete joint handoff");
        }
    }

    // The original channel still negotiates with clients that only support the frozen handoff.
    public record LiveHandoff(Handoff marker, HandoffState state) implements CustomPacketPayload {
        private static final Type<LiveHandoff> TYPE = payloadType("flight_handoff_live");
        static final StreamCodec<FriendlyByteBuf, LiveHandoff> CODEC = StreamCodec.of((buffer, handoff) -> {
            Handoff.CODEC.encode(buffer, handoff.marker());
            var state = handoff.state();
            buffer.writeVarLong(state.orbitTicks());
            buffer.writeUUID(state.plot());
            buffer.writeVec3(state.sourceAnchor());
            buffer.writeVec3(state.center());
            buffer.writeVec3(state.anchor());
            buffer.writeQuaternion(state.orientation());
            buffer.writeVec3(state.velocity());
            buffer.writeVec3(state.acceleration());
            buffer.writeVec3(state.angularVelocity());
            buffer.writeNullable(state.region(), HandoffRegion.CODEC::encode);
            buffer.writeVarInt(state.jointPositions().size());
            state.jointPositions().forEach(buffer::writeDouble);
            buffer.writeCollection(state.childPlots(), (out, id) -> out.writeUUID(id));
        }, buffer -> new LiveHandoff(Handoff.CODEC.decode(buffer), new HandoffState(buffer.readVarLong(),
                buffer.readUUID(), buffer.readVec3(), buffer.readVec3(), buffer.readVec3(), buffer.readQuaternion(),
                buffer.readVec3(), buffer.readVec3(), buffer.readVec3(), buffer.readNullable(HandoffRegion.CODEC::decode),
                readJoints(buffer), buffer.readCollection(FriendlyByteBuf.limitValue(ArrayList::new,
                        ShipDesign.MAX_MERGED_HULL_NODES - 1), in -> in.readUUID()))));

        private static List<Double> readJoints(FriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count >= ShipDesign.MAX_MERGED_HULL_NODES) {
                throw new DecoderException("Invalid joint count in flight handoff");
            }
            var values = new ArrayList<Double>(count);
            for (int i = 0; i < count; i++) {
                double value = buffer.readDouble();
                if (!Double.isFinite(value)) throw new DecoderException("Invalid joint position in flight handoff");
                values.add(value);
            }
            return values;
        }

        @Override
        public Type<LiveHandoff> type() {
            return TYPE;
        }
    }

    public enum Action {
        REMOVE, ADD_STAGE, REMOVE_STAGE, MOVE_ENGINE, MOVE_SEPARATOR, SAVE, LOAD, ASSEMBLE, MOVE_PARACHUTE, UNDO, REDO, OVERWRITE,
        RECOVERY_NONE, RECOVERY_HOME, RECOVERY_DOWNRANGE
    }

    public record Place(int container, int revision, int slot, ShipPlacement.Request request) implements CustomPacketPayload {
        private static final Type<Place> TYPE = payloadType("assembly_place");
        private static final StreamCodec<FriendlyByteBuf, Place> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            buffer.writeVarInt(payload.slot());
            var request = payload.request();
            buffer.writeVarInt(request.target());
            buffer.writeVarInt(request.targetMarker());
            buffer.writeVarInt(request.partMarker());
            buffer.writeEnum(request.targetNormal());
            buffer.writeEnum(request.partNormal());
            buffer.writeVec3(request.hit());
            buffer.writeVarInt(request.turns());
            buffer.writeVarInt(request.symmetry());
        }, buffer -> new Place(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                new ShipPlacement.Request(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readEnum(Direction.class), buffer.readEnum(Direction.class), buffer.readVec3(),
                        buffer.readVarInt(), buffer.readVarInt())));

        @Override
        public Type<Place> type() {
            return TYPE;
        }
    }

    public record Edit(int container, int revision, Action action, int index, int stage) implements CustomPacketPayload {
        private static final Type<Edit> TYPE = payloadType("assembly_edit");
        private static final StreamCodec<FriendlyByteBuf, Edit> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            buffer.writeEnum(payload.action());
            buffer.writeVarInt(payload.index());
            buffer.writeVarInt(payload.stage());
        }, buffer -> new Edit(buffer.readVarInt(), buffer.readVarInt(), buffer.readEnum(Action.class),
                buffer.readVarInt(), buffer.readVarInt()));

        @Override
        public Type<Edit> type() {
            return TYPE;
        }
    }

    public record HullEdit(int container, int revision, int slot, AssemblyHullEditor.Request request)
            implements CustomPacketPayload {
        public static final Type<HullEdit> TYPE = payloadType("assembly_hull_edit");
        private static final StreamCodec<FriendlyByteBuf, HullEdit> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            buffer.writeVarInt(payload.slot());
            var request = payload.request();
            buffer.writeEnum(request.operation());
            buffer.writeBlockPos(request.target());
            buffer.writeEnum(request.face());
            buffer.writeEnum(request.direction());
            buffer.writeEnum(request.scope());
            buffer.writeEnum(request.color());
            buffer.writeByte(request.symmetry());
        }, buffer -> new HullEdit(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                new AssemblyHullEditor.Request(buffer.readEnum(AssemblyHullEditor.Operation.class), buffer.readBlockPos(),
                        buffer.readEnum(Direction.class), buffer.readEnum(Direction.class),
                        buffer.readEnum(Scope.class),
                        buffer.readEnum(DyeColor.class), buffer.readUnsignedByte())));

        @Override
        public Type<HullEdit> type() {
            return TYPE;
        }
    }

    public record BlueprintInsert(int container, int revision, int slot, BlueprintInsertion.Request request)
            implements CustomPacketPayload {
        public static final Type<BlueprintInsert> TYPE = payloadType("assembly_blueprint_insert");
        private static final StreamCodec<FriendlyByteBuf, BlueprintInsert> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            buffer.writeVarInt(payload.slot());
            var request = payload.request();
            buffer.writeBlockPos(request.target());
            buffer.writeEnum(request.face());
            buffer.writeEnum(request.sourceFace());
            buffer.writeByte(request.turns());
            buffer.writeByte(request.symmetry());
        }, buffer -> new BlueprintInsert(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                new BlueprintInsertion.Request(buffer.readBlockPos(), buffer.readEnum(Direction.class),
                        buffer.readEnum(Direction.class), buffer.readUnsignedByte(), buffer.readUnsignedByte())));

        @Override
        public Type<BlueprintInsert> type() {
            return TYPE;
        }
    }

    record TableState(int baseRevision, @Nullable AssemblyDesignPatch patch, int overwriteSlot, int overwriteMillis,
                      State state) implements CustomPacketPayload {
        static final Type<TableState> TYPE = payloadType("assembly_table_state");
        // State uses trailing optional fields and must be last.
        private static final StreamCodec<RegistryFriendlyByteBuf, TableState> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TableState::baseRevision,
                ByteBufCodecs.optional(AssemblyDesignPatch.CODEC), payload -> Optional.ofNullable(payload.patch()),
                ByteBufCodecs.VAR_INT, TableState::overwriteSlot,
                ByteBufCodecs.VAR_INT, TableState::overwriteMillis,
                State.CODEC, TableState::state,
                (revision, patch, slot, millis, state) -> new TableState(revision, patch.orElse(null), slot, millis, state));

        @Override
        public Type<TableState> type() {
            return TYPE;
        }
    }

    public record Clear(int container, int revision) implements CustomPacketPayload {
        public static final Type<Clear> TYPE = payloadType("assembly_clear");
        private static final StreamCodec<FriendlyByteBuf, Clear> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Clear::container, ByteBufCodecs.VAR_INT, Clear::revision, Clear::new);

        @Override
        public Type<Clear> type() {
            return TYPE;
        }
    }

    public record ConfirmHull(int container, int revision, int stageCount, List<NodeStages> nodes,
            List<Integer> separators, Map<BlockPos, Axis> fairingSeams, Map<Integer, RecoveryPlan> recoveries)
            implements CustomPacketPayload {
        public ConfirmHull(int container, int revision, int stageCount, List<NodeStages> nodes,
                List<Integer> separators, Map<BlockPos, Axis> fairingSeams) {
            this(container, revision, stageCount, nodes, separators, fairingSeams, Map.of());
        }

        private static final StreamCodec<FriendlyByteBuf, Map<Integer, RecoveryPlan>> RECOVERIES = ByteBufCodecs.map(
                HashMap::new, ByteBufCodecs.VAR_INT, StreamCodec.of((FriendlyByteBuf buffer, RecoveryPlan plan) -> {
                    buffer.writeEnum(plan.target());
                    buffer.writeVarInt(plan.reserveKg());
                }, buffer -> new RecoveryPlan(buffer.readEnum(RecoveryPlan.Target.class), buffer.readVarInt())),
                ShipDesign.MAX_ASSEMBLY_NODES);
        private static final Type<ConfirmHull> TYPE = payloadType("hull_preview_confirm");
        private static final StreamCodec<FriendlyByteBuf, List<NodeStages>> NODE_STAGES =
                NodeStages.CODEC.apply(ByteBufCodecs.list(ShipDesign.MAX_ASSEMBLY_NODES));
        private static final StreamCodec<ByteBuf, List<Integer>> SEPARATOR_STAGES =
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(ShipDesign.MAX_ASSEMBLY_NODE_LINKS));
        static final StreamCodec<FriendlyByteBuf, ConfirmHull> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            buffer.writeVarInt(payload.stageCount());
            NODE_STAGES.encode(buffer, payload.nodes());
            SEPARATOR_STAGES.encode(buffer, payload.separators());
            if (!payload.fairingSeams().isEmpty() || !payload.recoveries().isEmpty()) {
                FAIRING_SEAMS_CODEC.encode(buffer, payload.fairingSeams());
                if (!payload.recoveries().isEmpty()) RECOVERIES.encode(buffer, payload.recoveries());
            }
        }, buffer -> new ConfirmHull(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                NODE_STAGES.decode(buffer), SEPARATOR_STAGES.decode(buffer),
                buffer.isReadable() ? Map.copyOf(FAIRING_SEAMS_CODEC.decode(buffer)) : Map.of(),
                buffer.isReadable() ? Map.copyOf(RECOVERIES.decode(buffer)) : Map.of()));

        public static ConfirmHull of(AssemblyMenu menu) {
            var design = menu.design();
            var plans = new HashMap<Integer, RecoveryPlan>();
            for (var section : RecoveryPlan.sections(design)) {
                var plan = design.nodes().get(section.command()).recovery();
                if (plan.enabled()) plans.put(section.command(), plan);
            }
            // Optional rigid shells are appended by the server and have no staging actions.
            return new ConfirmHull(menu.containerId, menu.revision(), design.stageCount(),
                    design.nodes().stream().filter(ConfirmHull::hasStageAssignment)
                            .map(node -> new NodeStages(node.engineStage(), node.parachuteStage())).toList(),
                    design.links().stream().filter(link -> hasStageAssignment(design.nodes().get(link.first().node()))
                            && hasStageAssignment(design.nodes().get(link.second().node())))
                            .map(ShipDesign.Link::separationStage).toList(), menu.fairingSeams(), Map.copyOf(plans));
        }

        private static boolean hasStageAssignment(ShipDesign.Node node) {
            return node.shell() == null || EnvelopeFairings.isLobe(node) || MarkerShellAssembly.hasCells(node);
        }

        @Nullable
        ShipDesign apply(ShipDesign design) {
            if (stageCount < 1 || stageCount > ShipDesign.MAX_STAGES || nodes.size() != design.nodes().size()
                    || separators.size() != design.links().size()) {
                return null;
            }
            var stagedNodes = new ArrayList<ShipDesign.Node>(nodes.size());
            for (int i = 0; i < nodes.size(); i++) {
                var node = design.nodes().get(i);
                var stages = nodes.get(i);
                if (!validStage(node.engineStage(), stages.engine()) || !validStage(node.parachuteStage(), stages.parachute())) {
                    return null;
                }
                stagedNodes.add(node.withStages(stages.engine(), stages.parachute()));
            }
            var stagedLinks = new ArrayList<ShipDesign.Link>(separators.size());
            for (int i = 0; i < separators.size(); i++) {
                var link = design.links().get(i);
                int stage = separators.get(i);
                if (!validStage(link.separationStage(), stage)) {
                    return null;
                }
                stagedLinks.add(link.withStage(stage));
            }
            for (var fairing : HullFairings.groups(design)) {
                int stage = separators.get(fairing.links().getFirst());
                if (fairing.links().stream().anyMatch(index -> separators.get(index) != stage)) {
                    return null;
                }
            }
            var result = new ShipDesign(stagedNodes, stagedLinks, stageCount);
            int applied = 0;
            for (var section : RecoveryPlan.sections(result)) {
                var plan = recoveries.get(section.command());
                if (plan != null) {
                    if (!plan.enabled() || plan.reserveKg() < 0 || plan.reserveKg() > section.capacity()) return null;
                    applied++;
                }
                result = section.apply(result, plan == null ? RecoveryPlan.NONE : plan);
            }
            return applied == recoveries.size() ? result : null;
        }

        private boolean validStage(int original, int stage) {
            return original < 0 ? stage == -1 : stage >= 0 && stage < stageCount;
        }

        @Override
        public Type<ConfirmHull> type() {
            return TYPE;
        }
    }

    public record ToggleInterstage(int link, ConfirmHull confirmation) implements CustomPacketPayload {
        public static final Type<ToggleInterstage> TYPE = payloadType("hull_preview_toggle_interstage");
        private static final StreamCodec<FriendlyByteBuf, ToggleInterstage> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ToggleInterstage::link, ConfirmHull.CODEC, ToggleInterstage::confirmation, ToggleInterstage::new);

        @Override
        public Type<ToggleInterstage> type() {
            return TYPE;
        }
    }

    public record ToggleFairing(BlockPos fairing, ConfirmHull confirmation) implements CustomPacketPayload {
        public static final Type<ToggleFairing> TYPE = payloadType("hull_preview_toggle_fairing");
        private static final StreamCodec<FriendlyByteBuf, ToggleFairing> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ToggleFairing::fairing, ConfirmHull.CODEC, ToggleFairing::confirmation, ToggleFairing::new);

        @Override
        public Type<ToggleFairing> type() {
            return TYPE;
        }
    }

    record NodeStages(int engine, int parachute) {
        private static final StreamCodec<FriendlyByteBuf, NodeStages> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, NodeStages::engine, ByteBufCodecs.VAR_INT, NodeStages::parachute, NodeStages::new);
    }

    public record WorldPlace(int target, InteractionHand hand, Vec3 hit, WorldPartPlacement.Options options)
            implements CustomPacketPayload {
        private static final Type<WorldPlace> TYPE = payloadType("world_assembly_place");
        private static final StreamCodec<FriendlyByteBuf, WorldPlace> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.target());
            buffer.writeEnum(payload.hand());
            buffer.writeVec3(payload.hit());
            buffer.writeBoolean(payload.options().surface());
            buffer.writeVarInt(payload.options().source());
            buffer.writeVarInt(payload.options().turns());
            buffer.writeVarInt(payload.options().symmetry());
        }, buffer -> new WorldPlace(buffer.readVarInt(), buffer.readEnum(InteractionHand.class), buffer.readVec3(),
                new WorldPartPlacement.Options(buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.isReadable() ? buffer.readVarInt() : 1)));

        @Override
        public Type<WorldPlace> type() {
            return TYPE;
        }
    }

    public record State(int container, int revision, ShipDesign design, String message, int count,
            @Nullable Component notice, double seaLevelDensity, double surfaceGravity, Map<BlockPos, Axis> fairingSeams,
            Map<Integer, Interstage.Status> interstages, List<AssemblyDiagnostic> diagnostics,
            Map<Integer, BlockPos> interstageFallbacks)
            implements CustomPacketPayload {
        // NBT charges Java objects and field names as well as the bytes sent for each face.
        private static final StreamCodec<RegistryFriendlyByteBuf, List<AssemblyDiagnostic>> DIAGNOSTICS_CODEC =
                ByteBufCodecs.fromCodecWithRegistries(AssemblyDiagnostic.LIST_CODEC,
                        () -> NbtAccounter.create(512L * MarkerShellAssembly.MAX_HIGHLIGHTS));
        public State(int container, int revision, ShipDesign design, String message, int count,
                @Nullable Component notice, double seaLevelDensity, double surfaceGravity, Map<BlockPos, Axis> fairingSeams,
                Map<Integer, Interstage.Status> interstages) {
            this(container, revision, design, message, count, notice, seaLevelDensity, surfaceGravity, fairingSeams,
                    interstages, List.of(), Map.of());
        }

        private static final Type<State> TYPE = payloadType("assembly_state");
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeVarInt(payload.revision());
            ShipDesign.FLIGHT_STREAM_CODEC.encode(buffer, payload.design());
            buffer.writeUtf(payload.message(), 64);
            buffer.writeVarInt(payload.count());
            boolean hasFallbacks = !payload.interstageFallbacks().isEmpty();
            boolean hasDiagnostics = !payload.diagnostics().isEmpty() || hasFallbacks;
            boolean hasInterstages = !payload.interstages().isEmpty() || hasDiagnostics;
            boolean hasSeams = !payload.fairingSeams().isEmpty() || hasInterstages;
            if (payload.notice() != null || payload.seaLevelDensity() > 0 || hasSeams) {
                ComponentSerialization.STREAM_CODEC.encode(buffer, payload.notice() == null ? Component.empty() : payload.notice());
            }
            if (payload.seaLevelDensity() > 0 || hasSeams) {
                buffer.writeDouble(payload.seaLevelDensity());
                buffer.writeDouble(payload.surfaceGravity());
            }
            if (hasSeams) {
                FAIRING_SEAMS_CODEC.encode(buffer, payload.fairingSeams());
            }
            if (hasInterstages) {
                INTERSTAGES_CODEC.encode(buffer, payload.interstages());
            }
            if (hasDiagnostics) {
                DIAGNOSTICS_CODEC.encode(buffer, payload.diagnostics());
            }
            if (hasFallbacks) {
                INTERSTAGE_FALLBACKS_CODEC.encode(buffer, payload.interstageFallbacks());
            }
        }, buffer -> {
            int container = buffer.readVarInt();
            int revision = buffer.readVarInt();
            var design = ShipDesign.FLIGHT_STREAM_CODEC.decode(buffer);
            String message = buffer.readUtf(64);
            int count = buffer.readVarInt();
            var notice = buffer.isReadable() ? ComponentSerialization.STREAM_CODEC.decode(buffer) : null;
            double density = buffer.isReadable() ? buffer.readDouble() : 0;
            double gravity = buffer.isReadable() ? buffer.readDouble() : 0;
            return new State(container, revision, design, message, count, Component.empty().equals(notice) ? null : notice,
                    density, gravity, buffer.isReadable() ? Map.copyOf(FAIRING_SEAMS_CODEC.decode(buffer)) : Map.of(),
                    buffer.isReadable() ? Map.copyOf(INTERSTAGES_CODEC.decode(buffer)) : Map.of(),
                    buffer.isReadable() ? List.copyOf(DIAGNOSTICS_CODEC.decode(buffer)) : List.of(),
                    buffer.isReadable() ? Map.copyOf(INTERSTAGE_FALLBACKS_CODEC.decode(buffer)) : Map.of());
        });

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    public record History(int container, String undo, String redo) implements CustomPacketPayload {
        private static final Type<History> TYPE = payloadType("assembly_history");
        private static final StreamCodec<FriendlyByteBuf, History> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeVarInt(payload.container());
            buffer.writeUtf(payload.undo(), 32);
            buffer.writeUtf(payload.redo(), 32);
        }, buffer -> new History(buffer.readVarInt(), buffer.readUtf(32), buffer.readUtf(32)));

        @Override
        public Type<History> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, path));
    }

    public record RendezvousInput(int shipId, Optional<UUID> target) implements CustomPacketPayload {
        private static final Type<RendezvousInput> TYPE = payloadType("rendezvous_input");
        private static final StreamCodec<FriendlyByteBuf, RendezvousInput> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RendezvousInput::shipId,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), RendezvousInput::target, RendezvousInput::new);

        public static boolean available(ICommonPacketListener connection) {
            return NetworkRegistry.hasChannel(connection, TYPE.id());
        }

        @Override
        public Type<RendezvousInput> type() {
            return TYPE;
        }
    }

    public record DockingLimits(double distance, double angle, double speed) implements CustomPacketPayload {
        private static final Type<DockingLimits> TYPE = payloadType("docking_limits");
        private static final StreamCodec<FriendlyByteBuf, DockingLimits> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, DockingLimits::distance, ByteBufCodecs.DOUBLE, DockingLimits::angle,
                ByteBufCodecs.DOUBLE, DockingLimits::speed, DockingLimits::new);

        @Nullable
        public static DockingLimits configured() {
            return ShipServerConfig.SPEC.isLoaded() ? from(ShipServerConfig.dockingLimits()) : null;
        }

        private static DockingLimits from(ShipDocking.CaptureLimits limits) {
            return new DockingLimits(limits.distance(), limits.angle(), limits.speed());
        }

        @Override
        public Type<DockingLimits> type() {
            return TYPE;
        }
    }

    private record SoftCaptureLimits(DockingLimits limits) implements CustomPacketPayload {
        private static final Type<SoftCaptureLimits> TYPE = payloadType("soft_capture_limits");
        private static final StreamCodec<FriendlyByteBuf, SoftCaptureLimits> CODEC =
                DockingLimits.CODEC.map(SoftCaptureLimits::new, SoftCaptureLimits::limits);

        @Override
        public Type<SoftCaptureLimits> type() {
            return TYPE;
        }
    }

    public record RendezvousPing(long sentNanos, long serverWorkNanos, double serverTick, float tickRate)
            implements CustomPacketPayload {
        private static final Type<RendezvousPing> TYPE = payloadType("rendezvous_ping");
        private static final StreamCodec<ByteBuf, RendezvousPing> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, RendezvousPing::sentNanos, ByteBufCodecs.VAR_LONG, RendezvousPing::serverWorkNanos,
                ByteBufCodecs.DOUBLE, RendezvousPing::serverTick, ByteBufCodecs.FLOAT, RendezvousPing::tickRate, RendezvousPing::new);

        public static boolean available(ICommonPacketListener connection) {
            return NetworkRegistry.hasChannel(connection, TYPE.id());
        }

        @Override
        public Type<RendezvousPing> type() {
            return TYPE;
        }
    }

    public record ManeuverGuidance(int shipId, Optional<ManeuverThrottle.Guidance> guidance) implements CustomPacketPayload {
        private static final Type<ManeuverGuidance> TYPE = payloadType("maneuver_guidance");
        private static final StreamCodec<FriendlyByteBuf, ManeuverGuidance> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.shipId());
            buf.writeNullable(payload.guidance().orElse(null), (out, sample) -> {
                writeVector(out, sample.direction());
                writeVector(out, sample.remaining());
                out.writeVarLong(sample.sampleTick());
                out.writeDouble(sample.ignitionSeconds());
                out.writeDouble(sample.nodeSeconds());
                out.writeDouble(sample.nodeDeltaV());
                out.writeBoolean(sample.automatic());
            });
        }, buf -> new ManeuverGuidance(buf.readVarInt(), Optional.ofNullable(buf.readNullable(in ->
                new ManeuverThrottle.Guidance(readVector(in), readVector(in), in.readVarLong(), in.readDouble(),
                        in.readDouble(), in.readDouble(), in.readBoolean())))));

        private static void writeVector(FriendlyByteBuf buf, Vector3dc vector) {
            buf.writeDouble(vector.x());
            buf.writeDouble(vector.y());
            buf.writeDouble(vector.z());
        }

        private static Vector3d readVector(FriendlyByteBuf buf) {
            return new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        public static boolean available(ICommonPacketListener connection) {
            return NetworkRegistry.hasChannel(connection, TYPE.id());
        }

        @Override
        public Type<ManeuverGuidance> type() {
            return TYPE;
        }
    }

    public record ManeuverStatus(int shipId, double nodeSeconds, ManeuverThrottle.Phase phase, Vec3 direction,
                                 Vec3 residualVelocity, ManeuverThrottle.Plan plan, double ignitionSeconds)
            implements CustomPacketPayload {
        private static final Type<ManeuverStatus> TYPE = payloadType("maneuver_status");
        private static final StreamCodec<FriendlyByteBuf, ManeuverStatus> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.shipId());
            buf.writeDouble(payload.nodeSeconds());
            buf.writeEnum(payload.phase());
            buf.writeVec3(payload.direction());
            buf.writeVec3(payload.residualVelocity());
            buf.writeEnum(payload.plan().method());
            buf.writeDouble(payload.plan().rcsSeconds());
            buf.writeDouble(payload.ignitionSeconds());
        }, buf -> new ManeuverStatus(buf.readVarInt(), buf.readDouble(), buf.readEnum(ManeuverThrottle.Phase.class),
                buf.readVec3(), buf.readVec3(), new ManeuverThrottle.Plan(buf.readEnum(ManeuverThrottle.Method.class),
                        buf.readDouble()), buf.readDouble()));

        void send(ServerPlayer pilot) {
            if (NetworkRegistry.hasChannel(pilot.connection, TYPE.id())) {
                PacketDistributor.sendToPlayer(pilot, this);
            }
        }

        @Override
        public Type<ManeuverStatus> type() {
            return TYPE;
        }
    }
}
