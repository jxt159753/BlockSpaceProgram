package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.ShipPanelClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class EngineControlNetworking {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_CHANGES = 128;
    private static final int MAX_ENGINES = ShipDesign.MAX_FLIGHT_LAYOUT_BYTES / 32;

    private EngineControlNetworking() {}

    public static boolean available(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, Request.TYPE.id())
                && NetworkRegistry.hasChannel(connection, Snapshot.TYPE.id());
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                handle(request, player);
            }
        });
        registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (snapshot, context) -> ShipPanelClient.receive(snapshot));
    }

    private static void handle(Request request, ServerPlayer player) {
        if (!(player.getVehicle() instanceof AssembledShipEntity ship) || ship.getId() != request.shipId()
                || !player.isAlive() || player.isSpectator() || !NetworkRegistry.hasChannel(player.connection, Snapshot.TYPE.id())) {
            logRejectedChanges(request, player);
            return;
        }
        var flight = ship.activeFlight();
        if (flight == null || flight.isDebris()) {
            logRejectedChanges(request, player);
            return;
        }
        boolean mayEdit = ship.canSelectFlightMode(player, flight) && !flight.isWrenchCarried();
        if (mayEdit) {
            if (!request.changes().isEmpty()) {
                flight.configureEngines(request.layout(), request.changes());
            }
            if (request.controlReference() != null) {
                flight.configureControlReference(request.layout(), request.controlReference());
            }
        } else {
            logRejectedChanges(request, player);
        }
        var reading = flight.engineReading();
        var rows = reading.engines().stream().map(engine -> new Row(engine.node(), engine.segment(), engine.status())).toList();
        PacketDistributor.sendToPlayer(player,
                new Snapshot(ship.getId(), mayEdit, reading.layout(), rows, reading.balance(), referenceOptions(ship)));
    }

    private static List<ReferenceOption> referenceOptions(AssembledShipEntity ship) {
        var design = ship.design();
        var damage = ship.damagedParts();
        var docking = ship.dockingState();
        var names = new HashMap<UUID, String>();
        docking.stages().forEach(block -> block.identity().ifPresent(identity ->
                names.put(identity.id(), ShipNames.customName(identity.name().orElse(null)))));
        names.put(ship.getUUID(), ShipNames.customName(ship.getCustomName()));
        var labels = new ShipNames.Labels(names);
        var options = new ArrayList<ReferenceOption>();
        for (int node = 0; node < design.nodes().size(); node++) {
            if (ShipControlReference.isCandidate(design, damage, node)) {
                var id = docking.originalShip(node).map(ShipDockingState.Identity::id).orElseGet(ship::getUUID);
                options.add(new ReferenceOption(node, Component.literal(labels.get(id).text())));
            }
        }
        return options;
    }

    private static void logRejectedChanges(Request request, ServerPlayer player) {
        if (!request.changes().isEmpty() || request.controlReference() != null) {
            LOGGER.debug("Discarded engine control changes for ship {} from {} without flight control", request.shipId(), player.getUUID());
        }
    }

    /** Reference numbers are one-based, with zero selecting the pilot's seat. */
    public record Request(int shipId, long layout, List<ShipEngineControl.Change> changes, @Nullable Integer controlReference)
            implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(id("engine_control_request"));
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, request) -> {
            buf.writeVarInt(request.shipId);
            buf.writeVarLong(request.layout);
            buf.writeCollection(request.changes, (out, change) -> {
                out.writeEnum(change.target());
                out.writeVarInt(change.id());
                out.writeNullable(change.enabled(), FriendlyByteBuf::writeBoolean);
                out.writeNullable(change.limit(), FriendlyByteBuf::writeVarInt);
            });
            buf.writeNullable(request.controlReference, FriendlyByteBuf::writeVarInt);
        }, buf -> new Request(buf.readVarInt(), buf.readVarLong(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_CHANGES), in -> new ShipEngineControl.Change(
                        in.readEnum(ShipEngineControl.Target.class), in.readVarInt(), in.readNullable(FriendlyByteBuf::readBoolean),
                        in.readNullable(FriendlyByteBuf::readVarInt))), buf.readNullable(FriendlyByteBuf::readVarInt)));

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Row(int node, int segment, ShipEngineControl.Status status) {}

    public record ReferenceOption(int node, Component originalShip) {
        private static final StreamCodec<RegistryFriendlyByteBuf, ReferenceOption> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ReferenceOption::node, ComponentSerialization.STREAM_CODEC,
                ReferenceOption::originalShip, ReferenceOption::new);
    }

    /** Rows are in engine number order. The client reads settings from the tracked ship. */
    public record Snapshot(int shipId, boolean mayEdit, long layout, List<Row> rows, ShipEngineControl.Balance balance,
                           List<ReferenceOption> references) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(id("engine_control_snapshot"));
        private static final StreamCodec<RegistryFriendlyByteBuf, List<ReferenceOption>> REFERENCES =
                ReferenceOption.CODEC.apply(ByteBufCodecs.list(ShipDesign.MAX_MERGED_NODES));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.of((buf, snapshot) -> {
            var balance = snapshot.balance;
            buf.writeVarInt(snapshot.shipId);
            buf.writeBoolean(snapshot.mayEdit);
            buf.writeVarLong(snapshot.layout);
            buf.writeDouble(balance.thrust());
            buf.writeDouble(balance.thrustToWeight());
            buf.writeDouble(balance.angle());
            buf.writeDouble(balance.imbalance());
            buf.writeCollection(snapshot.rows, (out, row) -> {
                out.writeVarInt(row.node());
                out.writeVarInt(row.segment());
                out.writeEnum(row.status());
            });
            REFERENCES.encode(buf, snapshot.references);
        }, buf -> {
            int shipId = buf.readVarInt();
            boolean mayEdit = buf.readBoolean();
            long layout = buf.readVarLong();
            var balance = new ShipEngineControl.Balance(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
            var rows = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_ENGINES), in -> new Row(
                    in.readVarInt(), in.readVarInt(), in.readEnum(ShipEngineControl.Status.class)));
            return new Snapshot(shipId, mayEdit, layout, rows, balance, REFERENCES.decode(buf));
        });

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, path);
    }
}
