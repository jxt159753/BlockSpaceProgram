package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles.Settings;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles.Values;
import java.util.EnumMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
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
        var registrar = event.registrar("1").optional();
        registrar.playToClient(TYPE, CODEC, (payload, context) -> NoseConeStyles.setClient(payload.settings()));
        registrar.playToClient(FairingMaterial.TYPE, FairingMaterial.CODEC,
                (payload, context) -> NoseConeStyles.setClientFairing(payload.surfaceDensity(), payload.heatResistance()));
    }

    public static void sync(OnDatapackSyncEvent event) {
        var payload = new NoseConeStyleNetworking(NoseConeStyles.server());
        var material = ShellMaterial.get(ShellMaterial.Kind.FAIRING);
        var fairing = new FairingMaterial(material.surfaceDensity(), material.heatResistance());
        event.getRelevantPlayers().forEach(player -> {
            if (NetworkRegistry.hasChannel(player.connection, TYPE.id())) {
                PacketDistributor.sendToPlayer(player, payload);
            }
            if (NetworkRegistry.hasChannel(player.connection, FairingMaterial.TYPE.id())) {
                PacketDistributor.sendToPlayer(player, fairing);
            }
        });
    }

    // Keep the fixed nose_cone_styles payload readable by older clients.
    private record FairingMaterial(double surfaceDensity, double heatResistance) implements CustomPacketPayload {
        private static final Type<FairingMaterial> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fairing_material"));
        private static final StreamCodec<FriendlyByteBuf, FairingMaterial> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, FairingMaterial::surfaceDensity, ByteBufCodecs.DOUBLE, FairingMaterial::heatResistance,
                FairingMaterial::new);

        @Override
        public Type<FairingMaterial> type() {
            return TYPE;
        }
    }

    @Override
    public Type<NoseConeStyleNetworking> type() {
        return TYPE;
    }
}
