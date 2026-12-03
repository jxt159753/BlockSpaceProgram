package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.ShipPanelClient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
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
        var registrar = event.registrar("1").optional();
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
        if (mayEdit && !request.changes().isEmpty()) {
            flight.configureEngines(request.layout(), request.changes());
        } else if (!mayEdit) {
            logRejectedChanges(request, player);
        }
        var reading = flight.engineReading();
        var rows = reading.engines().stream().map(engine -> new Row(engine.node(), engine.segment(), engine.status())).toList();
        PacketDistributor.sendToPlayer(player, new Snapshot(ship.getId(), mayEdit, reading.layout(), rows, reading.balance()));
    }

    private static void logRejectedChanges(Request request, ServerPlayer player) {
        if (!request.changes().isEmpty()) {
            LOGGER.debug("Discarded engine control changes for ship {} from {} without flight control", request.shipId(), player.getUUID());
        }
    }

    public record Request(int shipId, long layout, List<ShipEngineControl.Change> changes) implements CustomPacketPayload {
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
        }, buf -> new Request(buf.readVarInt(), buf.readVarLong(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_CHANGES), in -> new ShipEngineControl.Change(
                        in.readEnum(ShipEngineControl.Target.class), in.readVarInt(), in.readNullable(FriendlyByteBuf::readBoolean),
                        in.readNullable(FriendlyByteBuf::readVarInt)))));

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Row(int node, int segment, ShipEngineControl.Status status) {}

    /** Rows are in engine number order. The client reads settings from the tracked ship. */
    public record Snapshot(int shipId, boolean mayEdit, long layout, List<Row> rows, ShipEngineControl.Balance balance)
            implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(id("engine_control_snapshot"));
        static final StreamCodec<FriendlyByteBuf, Snapshot> CODEC = StreamCodec.of((buf, snapshot) -> {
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
        }, buf -> {
            int shipId = buf.readVarInt();
            boolean mayEdit = buf.readBoolean();
            long layout = buf.readVarLong();
            var balance = new ShipEngineControl.Balance(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
            var rows = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_ENGINES), in -> new Row(
                    in.readVarInt(), in.readVarInt(), in.readEnum(ShipEngineControl.Status.class)));
            return new Snapshot(shipId, mayEdit, layout, rows, balance);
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
