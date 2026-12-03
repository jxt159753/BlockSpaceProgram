package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class RemoteControlTest {
    @Test
    public void permitsOwnerCurrentTeamOperatorAndHost() {
        UUID owner = UUID.randomUUID();
        UUID pilot = UUID.randomUUID();
        assertTrue(RemoteControlSession.mayControl(owner, owner, false, false, ignored -> false));
        assertTrue(RemoteControlSession.mayControl(pilot, owner, false, false, owner::equals));
        assertTrue(RemoteControlSession.mayControl(pilot, owner, true, false, ignored -> false));
        assertTrue(RemoteControlSession.mayControl(pilot, owner, false, true, ignored -> false));
        assertFalse(RemoteControlSession.mayControl(pilot, owner, false, false, ignored -> false));
        assertFalse(RemoteControlSession.mayControl(pilot, null, false, false, ignored -> true));
        assertTrue(RemoteControlSession.mayControl(pilot, null, true, false, ignored -> false));
    }

    @Test
    public void preservesPositionAnglesAndOptionalOrbit() {
        var overworld = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));
        var ground = new RemoteControlReturn(overworld, new Vec3(10003.51, -60, -10002.49), 37.125F, -12.5F,
                Optional.empty());
        assertEquals(ground, RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, encode(ground)).getOrThrow());

        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(140_000, 0, 0, 0, 0, 0, 2));
        var orbital = new RemoteControlReturn(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "orbital_space")),
                new Vec3(0, 4096, 0), -177F, 84.875F, Optional.of(new OrbitalRegion.ReturnOrbit(orbit, 17.5)));
        assertEquals(orbital, RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, encode(orbital)).getOrThrow());
    }

    @Test
    public void rejectsDamagedReturnData() {
        var dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));
        var point = new RemoteControlReturn(dimension, new Vec3(12.5, 63, -14.3), 61F, 12F, Optional.empty());
        var noPosition = encode(point);
        noPosition.remove("position");
        assertTrue(RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, noPosition).error().isPresent());

        var badAngle = encode(point);
        badAngle.putFloat("yaw", Float.NaN);
        assertTrue(RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, badAngle).error().isPresent());

        var badOrbit = encode(point);
        badOrbit.put("orbit", new CompoundTag());
        assertTrue(RemoteControlReturn.CODEC.parse(NbtOps.INSTANCE, badOrbit).error().isPresent());
    }

    private static CompoundTag encode(RemoteControlReturn point) {
        return (CompoundTag) RemoteControlReturn.CODEC.encodeStart(NbtOps.INSTANCE, point).getOrThrow();
    }
}
