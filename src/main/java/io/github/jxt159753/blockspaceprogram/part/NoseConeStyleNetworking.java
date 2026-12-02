package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles.Settings;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles.Values;
import java.util.EnumMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Updates world previews after a server datapack reload. Assembled shells retain their saved values. */
public record NoseConeStyleNetworking(Settings settings) implements CustomPacketPayload {
    private static final Type<NoseConeStyleNetworking> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "nose_cone_styles"));
    private static final StreamCodec<FriendlyByteBuf, NoseConeStyleNetworking> CODEC = StreamCodec.of((buffer, payload) -> {
        var settings = payload.settings();
        for (var style : Style.values()) {
            var values = settings.values(style);
            buffer.writeDouble(values.lengthRatio());
            buffer.writeDouble(values.dragCoefficient());
        }
        buffer.writeDouble(settings.surfaceDensity());
        buffer.writeDouble(settings.heatResistance());
    }, buffer -> {
        var styles = new EnumMap<Style, Values>(Style.class);
        for (var style : Style.values()) {
            styles.put(style, new Values(buffer.readDouble(), buffer.readDouble()));
        }
        return new NoseConeStyleNetworking(new Settings(styles, buffer.readDouble(), buffer.readDouble()));
    });

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC,
                (payload, context) -> NoseConeStyles.setClient(payload.settings()));
    }

    public static void sync(OnDatapackSyncEvent event) {
        var payload = new NoseConeStyleNetworking(NoseConeStyles.server());
        event.getRelevantPlayers().filter(player -> NetworkRegistry.hasChannel(player.connection, TYPE.id()))
                .forEach(player -> PacketDistributor.sendToPlayer(player, payload));
    }

    @Override
    public Type<NoseConeStyleNetworking> type() {
        return TYPE;
    }
}
