package io.github.jxt159753.blockspaceprogram.orbit;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OrbitalSunlightTest {
    private static final double ORBIT_RADIUS = 70_000;
    private static final CelestialBody EARTH = OrbitalSystem.legacy().body(OrbitalSystem.MOTHER_PLANET);
    private static final OrbitalSystem SYSTEM = new OrbitalSystem(EARTH);
    private static final double PERIOD = 2 * Math.PI * Math.sqrt(Math.pow(ORBIT_RADIUS, 3) / EARTH.gravitationalParameter());

    @Test
    public void surfaceSunUsesTheSameLocalFrameAsTheSky() {
        var system = OrbitalSystem.legacy();
        for (var body : system.bodies()) {
            var surface = new Vec3(12_345, 65, -8_789);
            for (double time : new double[] {0, 300, 600, 900}) {
                var frame = PlanetFrame.atDimension(system, body, 63, surface, time);
                var expected = frame.toDimensionDirection(new Vec3(0, 1, 0));
                var measured = OrbitalSunlight.surfaceSun(system, body, 63, surface, time);
                if (measured != null) {
                    assertEquals(0, expected.distanceTo(measured), 1e-12);
                }
            }
        }
        var ground = new Vec3(0, 63, 0);
        assertEquals(1, OrbitalSunlight.surfaceSun(SYSTEM, EARTH, 63, ground, 300).y, 1e-12);
        assertNull(OrbitalSunlight.surfaceSun(SYSTEM, EARTH, 63, ground, 900));
    }

    @Test
    public void eclipseDurationMatchesCircularOrbit() {
        var orbit = circular(0);
        int dark = 0;
        int steps = (int) Math.ceil(PERIOD * 20);
        for (int i = 0; i < steps; i++) {
            double time = (i + 0.5) * PERIOD / steps;
            if (inShadow(SYSTEM, orbit, time)) {
                dark++;
            }
        }
        double measured = dark * PERIOD / steps;
        double expected = 2 * Math.asin(EARTH.radius() / ORBIT_RADIUS) / (2 * Math.PI) * PERIOD;
        System.out.printf("70 km eclipse: %.3f s, analytic %.3f s%n", measured, expected);
        assertEquals(expected, measured, 1);
        var sun = new Vec3(0, 1, 0);
        assertFalse(OrbitalSunlight.intersectsSphere(new Vec3(0, EARTH.radius(), 0), sun, EARTH.radius()));
        assertTrue(OrbitalSunlight.intersectsSphere(new Vec3(0, -EARTH.radius(), 0), sun, EARTH.radius()));
        assertFalse(OrbitalSunlight.intersectsSphere(new Vec3(EARTH.radius(), -ORBIT_RADIUS, 0), sun, EARTH.radius()));
    }

    @Test
    public void onlyTheCenterOfTheOrbitCastsAnEclipse() {
        var system = OrbitalSystem.legacy();
        var moon = system.body(OrbitalSystem.MOON);
        var behindMoon = new Vec3(0, -100_000, 0);
        var earthRelative = system.bodyState(moon.id(), 0).position().add(behindMoon);
        var velocity = new Vec3(200, 0, 0);
        var earthOrbit = new Orbit(EARTH.id(),
                OrbitElements.fromState(EARTH.gravitationalParameter(), new OrbitalState(earthRelative, velocity), 0));
        var moonOrbit = new Orbit(moon.id(),
                OrbitElements.fromState(moon.gravitationalParameter(), new OrbitalState(behindMoon, velocity), 0));
        assertFalse(inShadow(system, earthOrbit, 0));
        assertTrue(inShadow(system, moonOrbit, 0));
    }

    @Test
    public void irradianceTracksDistanceAndTheStarDoesNotOccludeItself() {
        var system = StarSystemTest.farOrbit(false, 456);
        var ground = new Vec3(0, 63, 0);
        var home = system.body(EARTH.id());
        var noon = OrbitalSunlight.surfaceSun(system, home, 63, ground, 300);
        assertEquals(1, noon.length(), 0.01);
        assertEquals(1, noon.normalize().y, 1e-12);
        assertNull(OrbitalSunlight.surfaceSun(system, home, 63, ground, 900));
        var offset = new Vec3(0, 0, 115_500_000);
        var distant = OrbitalSunlight.flux(system, system.root(), offset, 900);
        assertEquals(4.0 / 9, distant.length(), 1e-12);
        assertEquals(-1, distant.normalize().z, 1e-12);
        var homePosition = system.bodyState(home.id(), 0).position();
        var sample = OrbitalSunlight.at(system, homePosition, 0);
        assertEquals(1, sample.intensity(), 1e-12);
        assertEquals(0.68755, Math.toDegrees(2 * Math.asin(sample.relativeRadius())), 1e-5);
        var front = sample.direction().scale(ORBIT_RADIUS);
        assertNull(OrbitalSunlight.flux(system, home, front.scale(-1), 0));
        assertEquals(1, OrbitalSunlight.flux(system, home, front, 0).length(), 0.01);
        System.out.printf("Irradiance at home noon %.9f, 1.5x distance %.9f%n", noon.length(), distant.length());
    }

    @Test
    public void theMoonFacesHomeButRepeatsItsSolarAngleAfterASynodicPeriod() {
        var system = StarSystemTest.farOrbit(false, 456);
        var moon = system.body(OrbitalSystem.MOON);
        var home = system.body(OrbitalSystem.MOTHER_PLANET);
        double month = moon.orbit().elements().period(home.gravitationalParameter());
        double year = home.orbit().elements().period(system.root().gravitationalParameter());
        double day = 1 / (1 / month - 1 / year);
        var ground = new Vec3(0, 63, 0);
        var initial = surfaceDirection(system, moon, ground, 0);
        assertTrue(initial.distanceTo(surfaceDirection(system, moon, ground, month)) > 0.01);
        assertEquals(0, initial.distanceTo(surfaceDirection(system, moon, ground, day)), 1e-10);
    }

    private static Vec3 surfaceDirection(OrbitalSystem system, CelestialBody moon, Vec3 ground, double seconds) {
        var frame = PlanetFrame.atDimension(system, moon, 63, ground, seconds);
        var position = system.bodyState(moon.id(), seconds).position();
        var home = system.bodyState(OrbitalSystem.MOTHER_PLANET, seconds).position();
        assertEquals(1, home.subtract(position).normalize().dot(frame.up()), 1e-12);
        return frame.toDimensionDirection(OrbitalSunlight.at(system, position.add(frame.relativePosition()), seconds).direction());
    }

    @Test
    public void endOfTickSamplingAtAHundredTimesWarpMatchesOneSecondSteps() {
        double reference = 0;
        double sampled = 0;
        double maximum = 0;
        for (int ship = 0; ship < 50; ship++) {
            var orbit = circular(ship * 2 * Math.PI / 50);
            double full = 0;
            for (int second = 1; second <= 7_200; second++) {
                full += watts(orbit, second);
            }
            double warped = 0;
            // At 100×, each real tick advances five orbital seconds.
            for (int to = 5; to <= 7_200; to += 5) {
                warped += watts(orbit, to) * 5;
            }
            reference += full;
            sampled += warped;
            maximum = Math.max(maximum, Math.abs(warped - full) / full);
        }
        System.out.printf("Fleet charge: %.4f%% aggregate error, %.4f%% max ship error%n",
                100 * Math.abs(sampled - reference) / reference, 100 * maximum);
        assertTrue(maximum <= 0.05);
    }

    private static Orbit circular(double phase) {
        return new Orbit(EARTH.id(), OrbitElements.fromSemiMajorAxis(ORBIT_RADIUS, 0, 0, 0, 0, phase, 0));
    }

    private static double watts(Orbit orbit, double seconds) {
        return inShadow(SYSTEM, orbit, seconds) ? 0 : 300;
    }

    private static boolean inShadow(OrbitalSystem system, Orbit orbit, double seconds) {
        return OrbitalSunlight.flux(system, system.body(orbit.center()),
                system.relativeState(orbit, seconds).position(), seconds) == null;
    }
}
