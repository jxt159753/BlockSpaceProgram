package io.github.jxt159753.blockspaceprogram.experiment.handoff;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class HandoffExperiment {
    public static final String ID = "bsp_seamless_handoff";
    public static final String MODE = System.getProperty("bsp.handoff.mode", "live");
    public static final boolean LIVE = MODE.equals("live");
    public static final Logger LOGGER = LogUtils.getLogger();

    private HandoffExperiment() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Preview.TYPE, Preview.CODEC,
                (preview, context) -> LiveHandoff.receive(preview));
    }

    public static void send(ServerPlayer player, Preview preview) {
        if (NetworkRegistry.hasChannel(player.connection, Preview.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, preview);
        }
    }

    public static boolean supports(ServerPlayer player) {
        return LIVE && NetworkRegistry.hasChannel(player.connection, Preview.TYPE.id());
    }

    public static long clock(ServerPlayer player) {
        return OrbitalSavedData.get(player.serverLevel().getServer()).orbitTicks();
    }

    public record RegionView(Vec3 origin, Orbit reference) {
        private static final StreamCodec<FriendlyByteBuf, RegionView> CODEC = StreamCodec.of(
                (buf, view) -> {
                    buf.writeVec3(view.origin());
                    ByteBufCodecs.fromCodec(Orbit.CODEC).encode(buf, view.reference());
                }, buf -> new RegionView(buf.readVec3(), ByteBufCodecs.fromCodec(Orbit.CODEC).decode(buf)));
    }

    public record Preview(UUID ship, ResourceLocation target, long orbitTicks, Vec3 center, Vec3 anchor,
                          Vec3 velocity, Quaterniond orientation, Vec3 angularVelocity, Optional<RegionView> region)
            implements CustomPacketPayload {
        private static final Type<Preview> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ID, "handoff_preview"));
        private static final StreamCodec<FriendlyByteBuf, Preview> CODEC = StreamCodec.of((buf, sample) -> {
            buf.writeUUID(sample.ship());
            buf.writeResourceLocation(sample.target());
            buf.writeLong(sample.orbitTicks());
            buf.writeVec3(sample.center());
            buf.writeVec3(sample.anchor());
            buf.writeVec3(sample.velocity());
            var rotation = sample.orientation();
            buf.writeDouble(rotation.x).writeDouble(rotation.y).writeDouble(rotation.z).writeDouble(rotation.w);
            buf.writeVec3(sample.angularVelocity());
            ByteBufCodecs.optional(RegionView.CODEC).encode(buf, sample.region());
        }, buf -> new Preview(buf.readUUID(), buf.readResourceLocation(), buf.readLong(), buf.readVec3(), buf.readVec3(),
                buf.readVec3(), new Quaterniond(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble()),
                buf.readVec3(), ByteBufCodecs.optional(RegionView.CODEC).decode(buf)));

        @Override
        public Type<Preview> type() {
            return TYPE;
        }
    }
}
