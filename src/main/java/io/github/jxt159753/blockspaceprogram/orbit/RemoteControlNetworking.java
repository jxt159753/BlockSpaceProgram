package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.RemoteControlClient;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession.Status;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class RemoteControlNetworking {
    private RemoteControlNetworking() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player && supported(player.connection)) {
                if (request.start()) {
                    RemoteControlSession.start(player, request.ship());
                } else {
                    PacketDistributor.sendToPlayer(player,
                            new Availability(request.ship(), RemoteControlSession.availability(player, request.ship())));
                }
            }
        });
        registrar.playToClient(Availability.TYPE, Availability.CODEC,
                (payload, context) -> RemoteControlClient.receiveAvailability(payload.ship(), payload.status()));
        registrar.playToClient(SessionState.TYPE, SessionState.CODEC,
                (payload, context) -> RemoteControlClient.receiveSessionState(payload.active()));
    }

    public static boolean supported(ICommonPacketListener connection) {
        return NetworkRegistry.hasChannel(connection, Request.TYPE.id())
                && NetworkRegistry.hasChannel(connection, Availability.TYPE.id())
                && NetworkRegistry.hasChannel(connection, SessionState.TYPE.id());
    }

    public static void request(UUID ship, boolean start) {
        PacketDistributor.sendToServer(new Request(ship, start));
    }

    static void sendSessionState(ServerPlayer player, boolean active) {
        if (NetworkRegistry.hasChannel(player.connection, SessionState.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new SessionState(active));
        }
    }

    private record Request(UUID ship, boolean start) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(id("remote_control_request"));
        static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Request::ship, ByteBufCodecs.BOOL, Request::start, Request::new);

        @Override public Type<Request> type() {
            return TYPE;
        }
    }

    private record Availability(UUID ship, Status status) implements CustomPacketPayload {
        static final Type<Availability> TYPE = new Type<>(id("remote_control_availability"));
        static final StreamCodec<FriendlyByteBuf, Availability> CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeUUID(value.ship());
            buffer.writeEnum(value.status());
        }, buffer -> new Availability(buffer.readUUID(), buffer.readEnum(Status.class)));

        @Override public Type<Availability> type() {
            return TYPE;
        }
    }

    private record SessionState(boolean active) implements CustomPacketPayload {
        static final Type<SessionState> TYPE = new Type<>(id("remote_control_session"));
        static final StreamCodec<ByteBuf, SessionState> CODEC = ByteBufCodecs.BOOL.map(SessionState::new, SessionState::active);

        @Override public Type<SessionState> type() {
            return TYPE;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, path);
    }
}
