package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.BlueprintScreen;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.Nullable;

public final class BlueprintNetworking {
    private BlueprintNetworking() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof AssemblyMenu menu
                    && menu.containerId == request.container && !menu.isWorldAssembly() && !menu.readOnly()
                    && menu.stillValid(player)) {
                menu.share(player, request);
            }
        });
        registrar.playToClient(Reply.TYPE, Reply.CODEC, (reply, context) -> BlueprintScreen.receive(reply));
    }

    public enum Action { EXPORT, PREVIEW, LOAD, INSERT, CANCEL }

    public record Request(int container, int revision, int id, Action action, int offset, int total, byte[] bytes,
                          @Nullable BlueprintInsertion.Request insertion) implements CustomPacketPayload {
        static final int SLICE = 15 * 1024;
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                BlockSpaceProgram.MOD_ID, "blueprint_request"));
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, packet) -> {
            buf.writeVarInt(packet.container);
            buf.writeVarInt(packet.revision);
            buf.writeInt(packet.id);
            buf.writeEnum(packet.action);
            if (packet.action == Action.PREVIEW) {
                buf.writeVarInt(packet.offset);
                buf.writeVarInt(packet.total);
                buf.writeByteArray(packet.bytes);
            } else if (packet.action == Action.INSERT) {
                var placement = packet.insertion;
                buf.writeBlockPos(placement.target());
                buf.writeEnum(placement.face());
                buf.writeEnum(placement.sourceFace());
                buf.writeByte(placement.turns());
                buf.writeByte(placement.symmetry());
            }
        }, buf -> {
            int container = buf.readVarInt();
            int revision = buf.readVarInt();
            int id = buf.readInt();
            var action = buf.readEnum(Action.class);
            boolean upload = action == Action.PREVIEW;
            return new Request(container, revision, id, action, upload ? buf.readVarInt() : 0,
                    upload ? buf.readVarInt() : 0, upload ? buf.readByteArray(SLICE) : new byte[0],
                    action == Action.INSERT ? new BlueprintInsertion.Request(buf.readBlockPos(), buf.readEnum(Direction.class),
                            buf.readEnum(Direction.class), buf.readUnsignedByte(), buf.readUnsignedByte()) : null);
        });

        @Override public Type<Request> type() { return TYPE; }
    }

    public static void send(AssemblyMenu menu, int id, Action action, @Nullable BlueprintInsertion.Request placement) {
        PacketDistributor.sendToServer(new Request(menu.containerId, menu.revision(), id, action, 0, 0, new byte[0], placement));
    }

    public static void preview(AssemblyMenu menu, int id, byte[] bytes) {
        for (int offset = 0; offset < bytes.length; offset += Request.SLICE) {
            var slice = Arrays.copyOfRange(bytes, offset, Math.min(offset + Request.SLICE, bytes.length));
            PacketDistributor.sendToServer(new Request(menu.containerId, menu.revision(), id, Action.PREVIEW,
                    offset, bytes.length, slice, null));
        }
    }

    public record Reply(int container, int revision, int id, Component error, byte[] file, Optional<ShipDesign> design)
            implements CustomPacketPayload {
        static final Type<Reply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                BlockSpaceProgram.MOD_ID, "blueprint_reply"));
        static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::container, ByteBufCodecs.VAR_INT, Reply::revision,
                ByteBufCodecs.INT, Reply::id, ComponentSerialization.STREAM_CODEC, Reply::error,
                ByteBufCodecs.byteArray(BlueprintFile.MAX_BYTES), Reply::file,
                ByteBufCodecs.optional(ShipDesign.BLUEPRINT_STREAM_CODEC), Reply::design, Reply::new);

        @Override public Type<Reply> type() { return TYPE; }
    }
}
