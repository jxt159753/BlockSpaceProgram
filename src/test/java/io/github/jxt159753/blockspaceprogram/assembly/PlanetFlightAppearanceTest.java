package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Appearance;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import org.junit.Test;

public class PlanetFlightAppearanceTest {
    @Test
    public void oldAppearancePayloadDefaultsToFullTint() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var oldAppearance = new CompoundTag();
            oldAppearance.putFloat("cloud_opacity", 0.4F);
            buffer.writeNbt(oldAppearance);

            var appearance = ByteBufCodecs.fromCodec(Appearance.CODEC).decode(buffer);
            assertEquals(0.4F, appearance.cloudOpacity(), 0);
            assertEquals(1, appearance.shaderPackTint(), 0);
        } finally {
            buffer.release();
        }
    }

    @Test
    public void tintCanBeDisabledOrReducedInAppearancePayload() {
        var codec = ByteBufCodecs.fromCodec(Appearance.CODEC);
        for (float strength : new float[]{0, 0.5F}) {
            var data = JsonParser.parseString("{\"shader_pack_tint\":" + strength + "}");
            var appearance = Appearance.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow();
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                codec.encode(buffer, appearance);
                assertEquals(strength, codec.decode(buffer).shaderPackTint(), 0);
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    public void tintOutsideUnitRangeIsRejected() {
        assertTrue(Appearance.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"shader_pack_tint\":-0.01}")).error().isPresent());
        assertTrue(Appearance.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"shader_pack_tint\":1.01}")).error().isPresent());
    }
}
