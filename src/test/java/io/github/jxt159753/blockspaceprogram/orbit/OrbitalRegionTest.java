package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.BuildMode;
import java.util.HashSet;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.junit.Test;

public class OrbitalRegionTest {
    @Test
    public void batchesOnlyOverworldEntryAtOrAboveAnEnabledThreshold() {
        assertEquals(BuildMode.PER_BLOCK, OrbitalRegion.entryBuildMode(Level.OVERWORLD, 8192, 0));
        assertEquals(BuildMode.PER_BLOCK, OrbitalRegion.entryBuildMode(Level.OVERWORLD, 2999, 3000));
        assertEquals(BuildMode.BATCHED, OrbitalRegion.entryBuildMode(Level.OVERWORLD, 3000, 3000));
        assertEquals(BuildMode.BATCHED, OrbitalRegion.entryBuildMode(Level.OVERWORLD, 8192, 3000));
        assertEquals(BuildMode.PER_BLOCK, OrbitalRegion.entryBuildMode(Level.NETHER, 8192, 3000));
    }

    @Test
    public void attitudeAndSkyUseTheSameOrbitalAxes() {
        var rotation = OrbitalRegion.toInertialRotation();
        for (var axis : List.of(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1))) {
            var direction = rotation.transform(new Vector3d(axis.x, axis.y, axis.z));
            var expected = OrbitalRegion.toInertial(axis);
            assertEquals(0, expected.distanceTo(new Vec3(direction.x, direction.y, direction.z)), 1e-12);
        }
    }

    @Test
    public void changingRegionPreservesInertialStateAtTheSameTime() {
        var system = OrbitalSystem.legacy();
        double now = 42;
        var first = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        var second = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(70_020, 0.001, 0, 0, 0, 0.01, 0));
        var source = new OrbitalRegion.Frame(system, first, OrbitalRegion.slotOrigin(1), now);
        var target = new OrbitalRegion.Frame(system, second, OrbitalRegion.ORIGIN, now);
        var local = new OrbitalState(source.worldOrigin().add(25, 30, -12), new Vec3(-4, 2, 5));
        var absolute = source.absolute(local);
        var translated = local.add(source.shiftTo(target));
        var after = target.absolute(translated);

        assertEquals(0, absolute.position().distanceTo(after.position()), 1e-8);
        assertEquals(0, absolute.velocity().distanceTo(after.velocity()), 1e-8);
        assertEquals(0, target.local(absolute).position().distanceTo(translated.position()), 1e-8);
    }

    @Test
    public void rebasingNearRadialDescentPreservesEveryMembersInertialState() {
        var system = OrbitalSystem.legacy();
        var moon = system.body(OrbitalSystem.MOON);
        double now = 42;
        var reference = new Orbit(moon.id(), OrbitElements.fromSemiMajorAxis(13_500, 0, 0, 0, 0, 0, now));
        var source = new OrbitalRegion.Frame(system, reference, OrbitalRegion.ORIGIN, now);

        for (double horizontalSpeed : List.of(0.0, 0.001, 0.1, 1.0)) {
            var relative = new OrbitalState(new Vec3(13_600, 0, 0), new Vec3(-12, horizontalSpeed, 0));
            var replacement = ShipOrbitHandoff.fitWithRadialFallback(moon, relative, now);
            var fitted = system.relativeState(replacement, now);
            assertEquals(0, relative.position().distanceTo(fitted.position()), 0.01);
            assertEquals(0, relative.velocity().distanceTo(fitted.velocity()), 0.001);
            if (horizontalSpeed == 0) {
                assertTrue(relative.position().cross(fitted.velocity()).lengthSqr() > 0);
            }

            var target = new OrbitalRegion.Frame(system, replacement, source.worldOrigin(), now);
            var anchor = source.local(system.bodyState(moon.id(), now).add(relative));
            var otherMember = new OrbitalState(anchor.position().add(64, 11, 5), anchor.velocity().add(3, -2, 1));
            var shift = source.shiftTo(target);
            for (var local : List.of(anchor, otherMember)) {
                var before = source.absolute(local);
                var after = target.absolute(local.add(shift));
                assertEquals(0, before.position().distanceTo(after.position()), 1e-8);
                assertEquals(0, before.velocity().distanceTo(after.velocity()), 1e-8);
            }
        }
    }

    @Test
    public void attitudePositionIncludesTheLocalOffsetAndUsesTheRegionsCentralBody() {
        var system = OrbitalSystem.legacy();
        double now = 42;
        var moon = system.body(OrbitalSystem.MOON);
        var orbit = new Orbit(moon.id(), OrbitElements.fromSemiMajorAxis(moon.radius() + 10_000, 0, 0, 0, 0, 0, 0));
        var frame = new OrbitalRegion.Frame(system, orbit, OrbitalRegion.slotOrigin(1), now);
        var local = new OrbitalState(frame.worldOrigin().add(25, 30, -12), Vec3.ZERO);
        var relative = frame.absolute(local).position().subtract(system.bodyState(moon.id(), now).position());

        assertEquals(0, frame.relativePosition(local.position()).distanceTo(OrbitalRegion.toLocal(relative)), 1e-8);
    }

    @Test
    public void slotOriginsAreDistinctAndKeepTheOriginalRegionOrigin() {
        var slots = new HashSet<Vec3>();
        for (int index = 0; index < 100; index++) {
            assertTrue(slots.add(OrbitalRegion.slotOrigin(index)));
        }
        assertEquals(OrbitalRegion.ORIGIN, OrbitalRegion.slotOrigin(0));
    }

    @Test
    public void requiresAWithinRangePairAndRejectsAnyFastNearbyPair() {
        var pilot = new OrbitalState(Vec3.ZERO, new Vec3(0, 710, 0));
        var atBoundary = new OrbitalState(new Vec3(1_000, 0, 0), pilot.velocity());
        var approach = new OrbitalState(new Vec3(999, 0, 0), new Vec3(0, 750, 0));
        var reverse = new OrbitalState(new Vec3(42, 0, 0), new Vec3(0, -710, 0));

        assertFalse(OrbitalRegion.canMerge(List.of(pilot), List.of(atBoundary), 1_000, 40));
        assertTrue(OrbitalRegion.canMerge(List.of(pilot), List.of(approach), 1_000, 40));
        assertFalse(OrbitalRegion.canMerge(List.of(pilot), List.of(approach, reverse), 1_000, 40));
    }
}
