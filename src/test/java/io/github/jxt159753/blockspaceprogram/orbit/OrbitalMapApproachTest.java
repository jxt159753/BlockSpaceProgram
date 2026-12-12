package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Conic;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Leg;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Motion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import org.junit.Test;

public class OrbitalMapApproachTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();
    private static final OrbitalSystem NO_MOON = new OrbitalSystem(SYSTEM.body(OrbitalSystem.MOTHER_PLANET));
    private static final int REFERENCE_STEPS = 720;

    @Test
    public void findsConjunctionOnCoplanarCircularOrbits() {
        var ship = homeOrbit(70_000, 0, 0);
        var target = homeOrbit(75_000, 0, 0.3);
        var track = OrbitalMapForecast.background(ship, false, 37);
        var destination = OrbitalMapForecast.ephemeris(target, false, null, track.from(), track.to());
        var reference = reference(ship, target::absolute, track.from(), track.to(), 0);
        double conjunction = 0.3 / (2 * Math.PI / ship.period() - 2 * Math.PI / target.period());

        assertEquals(conjunction, reference.seconds(), 0.01);
        assertEquals(5_000, reference.distance(), 0.001);
        assertMatchesReference(reference, OrbitalMapForecast.closest(track, destination));
    }

    @Test
    public void findsTheClosePassNearPeriapsisOnAHighlyEccentricOrbit() {
        var ship = homeOrbit(850_000, 0.91, -0.75);
        double periapsis = ship.timeAtAnomaly(0, 0);
        double targetPeriod = homeOrbit(81_000, 0, 0).period();
        var target = homeOrbit(81_000, 0, 0.15 - 2 * Math.PI * periapsis / targetPeriod);
        var track = OrbitalMapForecast.background(ship, false, 0);
        var destination = OrbitalMapForecast.ephemeris(target, false, null, track.from(), track.to());
        var reference = reference(ship, target::absolute, track.from(), track.to(), 0);

        assertTrue(Math.abs(reference.seconds() - periapsis) < 100);
        assertMatchesReference(reference, OrbitalMapForecast.closest(track, destination));
    }

    @Test
    public void distinguishesAGrazingSurfaceContactFromANearMiss() {
        var moon = SYSTEM.body(OrbitalSystem.MOON);
        DoubleFunction<Motion> target = seconds -> OrbitalMapOrbits.motion(SYSTEM.bodyState(moon.id(), seconds));
        for (double clearance : new double[] { -0.05, 0.05 }) {
            double eccentricity = 0.35;
            var ship = new OrbitalMapOrbits(SYSTEM, new Orbit(moon.id(), OrbitElements.fromSemiMajorAxis(
                    (moon.radius() + clearance) / (1 - eccentricity), eccentricity, 0, 0, 0, -1.9, 0)));
            // Keep both sides of periapsis to exercise the approach search before impact clipping.
            double to = ship.period();
            var track = new Track<>(List.of(new Leg<>(ship, 0, to, List.of(), 0)), List.of(), 0, to);
            var reference = reference(ship, target, 0, to, moon.radius());

            assertEquals(clearance < 0, reference.contact());
            if (reference.contact()) {
                assertEquals(ship.surfaceCrossing(0, true), reference.seconds(), 0.001);
            }
            assertMatchesReference(reference, OrbitalMapForecast.closest(track, target, moon.radius()));
        }
    }

    @Test
    public void choosesTheCloserOfTwoLocalMinimaInOneRevolution() {
        var ship = homeOrbit(180_000, 0, 0);
        var target = homeOrbit(90_000, 0.15, 3.2);
        var track = OrbitalMapForecast.background(ship, false, 0);
        var destination = OrbitalMapForecast.ephemeris(target, false, null, track.from(), track.to());
        double midpoint = ship.period() / 2;
        var early = reference(ship, target::absolute, 0, midpoint, 0);
        var late = reference(ship, target::absolute, midpoint, track.to(), 0);
        var reference = reference(ship, target::absolute, 0, track.to(), 0);

        assertTrue(early.seconds() > 0 && early.seconds() < midpoint);
        assertTrue(late.seconds() > midpoint && late.seconds() < track.to());
        assertTrue(Math.abs(early.distance() - late.distance()) > 1);
        assertMatchesReference(early.distance() < late.distance() ? early : late, reference);
        assertMatchesReference(reference, OrbitalMapForecast.closest(track, destination));
    }

    @Test
    public void findsTheClosestPassAcrossPatchedSoiLegs() {
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(345_000, 0, Math.PI, 0, 0, -0.5, 0));
        var track = OrbitalMapForecast.ephemeris(new OrbitalMapOrbits(SYSTEM, orbit), false, null, 0, 1_200);
        var moon = SYSTEM.body(OrbitalSystem.MOON);
        DoubleFunction<Motion> target = seconds -> OrbitalMapOrbits.motion(SYSTEM.bodyState(moon.id(), seconds));
        var references = track.legs().stream()
                .map(leg -> reference(leg.conic(), target, leg.from(), leg.to(), moon.radius())).toList();

        assertEquals(List.of(OrbitalSystem.MOTHER_PLANET, moon.id(), OrbitalSystem.MOTHER_PLANET),
                track.legs().stream().map(leg -> leg.conic().center()).toList());
        var lunarLeg = track.legs().get(1);
        assertEquals(track.legs().getFirst().to(), lunarLeg.from(), 0);
        assertEquals(lunarLeg.to(), track.legs().getLast().from(), 0);
        assertTrue(references.stream().noneMatch(Reference::contact));
        var reference = references.stream().min(Comparator.comparingDouble(Reference::distance)).orElseThrow();
        assertTrue("closest pass must be inside the lunar conic: " + reference,
                reference.seconds() > lunarLeg.from() && reference.seconds() < lunarLeg.to());
        assertMatchesReference(reference, OrbitalMapForecast.closest(track, target, moon.radius()));
    }

    private static OrbitalMapOrbits homeOrbit(double axis, double eccentricity, double meanAnomaly) {
        return new OrbitalMapOrbits(NO_MOON, new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(axis, eccentricity, 0, 0, 0, meanAnomaly, 0)));
    }

    private static Reference reference(Conic<?> ship, DoubleFunction<Motion> target, double from, double to, double radius) {
        DoubleUnaryOperator separation = time -> ship.absolute(time).position().subtract(target.apply(time).position())
                .lengthSquared();
        double seconds = OrbitalApproach.closestTime(separation, from, to, REFERENCE_STEPS);
        double limit = radius + 1e-6;
        boolean contact = radius > 0 && separation.applyAsDouble(seconds) <= limit * limit;
        if (contact) {
            seconds = OrbitalApproach.contactTime(separation, from, seconds, radius);
        }
        return new Reference(seconds, Math.sqrt(separation.applyAsDouble(seconds)), contact);
    }

    private static void assertMatchesReference(Reference reference, Approach actual) {
        assertNotNull(actual);
        assertMatchesReference(reference, new Reference(actual.seconds(), actual.distance(), actual.contact()));
    }

    private static void assertMatchesReference(Reference reference, Reference actual) {
        assertEquals("surface contact", reference.contact(), actual.contact());
        assertTrue("closest time: expected " + reference.seconds() + ", got " + actual.seconds(),
                Math.abs(reference.seconds() - actual.seconds()) < 1);
        assertTrue("closest distance: expected " + reference.distance() + ", got " + actual.distance(),
                Math.abs(reference.distance() - actual.distance()) < 1);
    }

    private record Reference(double seconds, double distance, boolean contact) {}
}
