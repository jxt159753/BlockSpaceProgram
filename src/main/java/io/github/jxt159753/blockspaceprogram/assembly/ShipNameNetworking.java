package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.netty.buffer.ByteBuf;
import java.util.List;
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
public final class ShipNameNetworking {
    public static final int BATCH_SIZE = 128;
    public static final StreamCodec<ByteBuf, List<Name>> NAMES = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Name::id,
            ByteBufCodecs.stringUtf8(2 * ShipNames.MAX_CODE_POINTS), Name::text, Name::new)
            .apply(ByteBufCodecs.list(BATCH_SIZE));

    private ShipNameNetworking() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TerminalNames.TYPE, TerminalNames.CODEC, (payload, context) -> {
            if (context.player().containerMenu instanceof FlightTerminalMenu menu && menu.containerId == payload.menuId()) {
                menu.receiveNames(payload.names());
            }
        });
    }

    static boolean supportsTerminalNames(ServerPlayer player) {
        return NetworkRegistry.hasChannel(player.connection, TerminalNames.TYPE.id());
    }

    static void sendTerminalNames(ServerPlayer player, int menuId, List<Name> names) {
        for (int i = 0; i < names.size(); i += BATCH_SIZE) {
            PacketDistributor.sendToPlayer(player, new TerminalNames(menuId, names.subList(i, Math.min(i + BATCH_SIZE, names.size()))));
        }
    }

    /** An empty string clears a previously sent name. */
    public record Name(UUID id, String text) {}

    private record TerminalNames(int menuId, List<Name> names) implements CustomPacketPayload {
        private static final Type<TerminalNames> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                BlockSpaceProgram.MOD_ID, "flight_terminal_names"));
        private static final StreamCodec<ByteBuf, TerminalNames> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TerminalNames::menuId, NAMES, TerminalNames::names, TerminalNames::new);

        @Override
        public Type<TerminalNames> type() {
            return TYPE;
        }
    }
}
