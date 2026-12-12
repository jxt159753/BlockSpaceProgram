package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.HandoffRegion;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.HandoffState;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.LiveHandoff;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LiveHandoffPayloadTest {
    @Test
    public void roundTripsAscentAndDescentSamples() {
        var reference = new CompoundTag();
        reference.putDouble("epoch_seconds", 500);
        var region = new HandoffRegion(new Vec3(0, 4096, 0), reference);
        roundTrip(ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "orbital_space"), region);
        roundTrip(ResourceLocation.withDefaultNamespace("overworld"), null);
    }

    private static void roundTrip(ResourceLocation destination, HandoffRegion region) {
        var marker = new Handoff(destination, UUID.randomUUID(), 90, new Quaternionf().rotateZ(1), true);
        var state = new HandoffState(10_000, UUID.randomUUID(), new Vec3(12, 5030, -5), new Vec3(0, 4096, 0),
                new Vec3(-1, 4094, 0), new Quaternionf().rotateX(.3F), new Vec3(3, 4, 5), new Vec3(2, 1, 0),
                new Vec3(.1, .2, -.1), region, region == null ? List.of() : List.of(45.0, -721.5, 1.75),
                region == null ? List.of() : List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
        var payload = new LiveHandoff(marker, state);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LiveHandoff.CODEC.encode(buffer, payload);
            assertEquals(payload, LiveHandoff.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
