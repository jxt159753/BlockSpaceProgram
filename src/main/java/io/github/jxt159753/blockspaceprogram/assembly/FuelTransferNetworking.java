package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.FuelTransferClient;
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

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class FuelTransferNetworking {
    private FuelTransferNetworking() {}

    public enum Action { READ, START, STOP }

    public static boolean available(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, Request.TYPE.id())
                && NetworkRegistry.hasChannel(connection, Snapshot.TYPE.id());
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()
                    && player.getVehicle() instanceof AssembledShipEntity ship && ship.getId() == request.shipId()
                    && NetworkRegistry.hasChannel(player.connection, Snapshot.TYPE.id())) {
                var control = ship.flightControl();
                if (control == null) {
                    return;
                }
                switch (request.action()) {
                    case READ -> {}
                    case START -> control.startFuelTransfer(request.layout(), request.source(), request.target());
                    case STOP -> control.stopFuelTransfer(request.layout());
                }
                PacketDistributor.sendToPlayer(player, new Snapshot(ship.getId(), control.fuelStatus()));
            }
        });
        registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (snapshot, context) -> FuelTransferClient.receive(snapshot));
    }

    public record Request(int shipId, Action action, long layout, int source, int target) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(id("fuel_transfer_request"));
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, request) -> {
            buf.writeVarInt(request.shipId);
            buf.writeEnum(request.action);
            buf.writeVarLong(request.layout);
            buf.writeVarInt(request.source);
            buf.writeVarInt(request.target);
        }, buf -> new Request(buf.readVarInt(), buf.readEnum(Action.class), buf.readVarLong(), buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Snapshot(int shipId, FuelTransfer.Reading reading) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(id("fuel_transfer_snapshot"));
        static final StreamCodec<FriendlyByteBuf, Snapshot> CODEC = StreamCodec.of((buf, snapshot) -> {
            var reading = snapshot.reading;
            buf.writeVarInt(snapshot.shipId);
            buf.writeVarLong(reading.layout());
            buf.writeDouble(reading.deltaV());
            buf.writeNullable(reading.order(), (out, order) -> {
                out.writeVarInt(order.source());
                out.writeVarInt(order.target());
            });
            buf.writeCollection(reading.segments(), (out, segment) -> {
                out.writeVarInt(segment.id());
                out.writeVarInt(segment.separationStage());
                out.writeDouble(segment.fuel());
                out.writeDouble(segment.capacity());
                out.writeCollection(segment.nodes(), FriendlyByteBuf::writeVarInt);
            });
        }, buf -> {
            int shipId = buf.readVarInt();
            long layout = buf.readVarLong();
            double deltaV = buf.readDouble();
            var order = buf.readNullable(in -> new FuelTransfer.Order(in.readVarInt(), in.readVarInt()));
            var segments = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, ShipDesign.MAX_MERGED_NODES), in -> {
                int id = in.readVarInt();
                int stage = in.readVarInt();
                double fuel = in.readDouble();
                double capacity = in.readDouble();
                List<Integer> nodes = in.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, ShipDesign.MAX_MERGED_NODES),
                        FriendlyByteBuf::readVarInt);
                return new FuelTransfer.Segment(id, stage, nodes, fuel, capacity);
            });
            return new Snapshot(shipId, new FuelTransfer.Reading(layout, segments, order, deltaV));
        });

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, name);
    }
}
