package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.RemoteControlClient;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class RemoteControlNetworking {
    private RemoteControlNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                if (request.start()) {
                    RemoteControlSession.start(player, request.ship());
                } else if (NetworkRegistry.hasChannel(player.connection, Availability.TYPE.id())) {
                    PacketDistributor.sendToPlayer(player,
                            new Availability(request.ship(), RemoteControlSession.available(player, request.ship())));
                }
            }
        });
        registrar.playToClient(Availability.TYPE, Availability.CODEC,
                (payload, context) -> RemoteControlClient.receive(payload.ship(), payload.available()));
    }

    public record Request(UUID ship, boolean start) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "probe_control_request"));
        static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Request::ship, ByteBufCodecs.BOOL, Request::start, Request::new);

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    record Availability(UUID ship, boolean available) implements CustomPacketPayload {
        static final Type<Availability> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "probe_control_available"));
        static final StreamCodec<ByteBuf, Availability> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Availability::ship, ByteBufCodecs.BOOL, Availability::available, Availability::new);

        @Override
        public Type<Availability> type() {
            return TYPE;
        }
    }
}
