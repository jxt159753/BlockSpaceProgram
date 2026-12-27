package io.github.jxt159753.blockspaceprogram.orbit;

import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOON;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOTHER_PLANET;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.STAR;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class StarTransferTest {
    private static final OrbitalSystem SYSTEM = StarSystemTest.farOrbit(false, 456);
    private static final OrbitalTimeWarp.Limit UNLIMITED = new OrbitalTimeWarp.Limit(Double.POSITIVE_INFINITY, "");
    private static final int STEP = 100_000;

    @Test
    public void escapeAndOneYearReturnAgreeWithTheMapAndStopShortOfTheEntry() {
        var orbit = resonantDeparture();
        var coast = OrbitalMapForecast.calculate(new OrbitalMapOrbits(SYSTEM, orbit), false, null, null, 0).coast();
        var patches = coast.markers().stream().filter(marker -> marker.kind() == OrbitalMapForecast.Kind.EXIT
                || marker.kind() == OrbitalMapForecast.Kind.ENTRY).limit(2).toList();
        assertEquals(2, patches.size());
        assertEquals(OrbitalMapForecast.Kind.EXIT, patches.getFirst().kind());
        assertEquals(OrbitalMapForecast.Kind.ENTRY, patches.getLast().kind());
        long tick = 0;
        for (var marker : patches) {
            assertEquals(MOTHER_PLANET, marker.body());
            var before = orbit.center();
            boolean stopped = false;
            while (before.equals(orbit.center()) && tick / 20.0 < marker.seconds() + 1) {
                int step = stopped ? 1 : STEP;
                var legs = SYSTEM.conics(orbit, tick / 20.0, (tick + step) / 20.0);
                var limit = UNLIMITED.beforeEntry(SYSTEM, legs);
                if (!stopped && Double.isFinite(limit.seconds())) {
                    assertEquals(STAR, before);
                    assertEquals("soi_entry", limit.reason());
                    step = limit.step(tick, STEP);
                    assertTrue((tick + step) / 20.0 < limit.seconds());
                    assertEquals(0, limit.step(tick + step, STEP));
                    stopped = true;
                }
                orbit = SYSTEM.advance(orbit, tick / 20.0, (tick + step) / 20.0);
                tick += step;
            }
            assertEquals(before.equals(STAR), stopped);
            assertEquals(stopped ? MOTHER_PLANET : STAR, orbit.center());
            double epoch = orbit.elements().epochSeconds();
            var observed = SYSTEM.absoluteState(orbit, epoch).position();
            double error = observed.distanceTo(OrbitalMapOrbits.minecraftVector(marker.position()));
            assertEquals(marker.seconds(), epoch, 0.001);
            assertTrue(error < 1);
            System.out.printf("333 m/s %s at %.6f s, marker error %.9f m%n", marker.kind(), epoch, error);
        }
        assertTrue(patches.getLast().seconds() < SYSTEM.body(MOTHER_PLANET).orbit().elements()
                .period(SYSTEM.root().gravitationalParameter()));
    }

    @Test
    public void aMoonFlybyEntirelyInsideOneStepStillStopsWarp() {
        var moon = SYSTEM.body(MOON).orbit();
        var state = SYSTEM.relativeState(moon, 1_000);
        var atFlyby = new OrbitalState(state.position().add(state.position().normalize().scale(30_000)),
                state.velocity().add(0, 0, 900));
        var path = new Orbit(MOTHER_PLANET, OrbitElements.fromState(
                SYSTEM.body(MOTHER_PLANET).gravitationalParameter(), atFlyby, 1_000));
        var legs = SYSTEM.conics(path, 0, 2_000);
        assertEquals(List.of(MOTHER_PLANET, MOON, MOTHER_PLANET), legs.stream().map(Orbit::center).toList());
        var limit = UNLIMITED.beforeEntry(SYSTEM, legs);
        assertEquals(legs.get(1).elements().epochSeconds(), limit.seconds(), 0);
        assertEquals(0, limit.step((long) (limit.seconds() * 20), STEP));
    }

    @Test
    public void starCrossingIsDetectedEvenIfTheShipReemergesBeforeTheEndOfTheStep() {
        var start = new Orbit(STAR, OrbitElements.fromSemiMajorAxis(600_000, 0.5, 0, 0, 0, Math.PI, 0));
        double duration = start.elements().period(SYSTEM.root().gravitationalParameter());
        var crossing = OrbitalDescent.advance(SYSTEM, start, 0, duration, Map.of(), (a, b) -> {}).descent();
        assertNotNull(crossing);
        assertTrue(crossing.seconds() < duration / 2);
        assertEquals(SYSTEM.root().radius(), crossing.state(SYSTEM).position().length(), 1e-6);
        assertNull(OrbitalDescent.advance(SYSTEM, start, crossing.seconds(), duration, Map.of(), (a, b) -> {}).descent());
        var next = OrbitalDescent.advance(SYSTEM, start, duration, 2 * duration, Map.of(), (a, b) -> {}).descent();
        assertEquals(crossing.seconds() + duration, next.seconds(), 1e-8);
        var inside = new Orbit(STAR, OrbitElements.fromSemiMajorAxis(400_000, 0, 0, 0, 0, 0, 0));
        assertEquals(0, OrbitalDescent.advance(SYSTEM, inside, 0, 1, Map.of(), (a, b) -> {}).descent().seconds(), 0);
        var grazing = new Orbit(STAR, OrbitElements.fromSemiMajorAxis(600_000, 0.2, 0, 0, 0, Math.PI, 0));
        assertNull(OrbitalDescent.advance(SYSTEM, grazing, 0, duration, Map.of(), (a, b) -> {}).descent());
    }

    // Rotate a prograde burn until the new orbit has the same semi-major axis as the home planet.
    private static Orbit resonantDeparture() {
        double lo = 0;
        double left = axisError(0);
        for (int i = 1; i <= 128; i++) {
            double hi = 2 * Math.PI * i / 128;
            double right = axisError(hi);
            if (left * right <= 0) {
                for (int j = 0; j < 44; j++) {
                    double mid = (lo + hi) / 2;
                    if (axisError(mid) * left > 0) lo = mid;
                    else hi = mid;
                }
                return departure(lo);
            }
            lo = hi;
            left = right;
        }
        throw new AssertionError("No one-year return found");
    }

    private static double axisError(double angle) {
        var next = SYSTEM.nextPatch(departure(angle), 0, 14_400);
        if (next == null || !next.center().equals(STAR)) return Double.NaN;
        return next.elements().semiMajorAxis() - SYSTEM.body(MOTHER_PLANET).orbit().elements().semiMajorAxis();
    }

    private static Orbit departure(double angle) {
        var parking = new Orbit(MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, angle, 0));
        return new ManeuverNode(0, new Vec3(333, 0, 0)).apply(SYSTEM, parking);
    }
}
