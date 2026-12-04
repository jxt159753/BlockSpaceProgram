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
                var expected = frame.toDimensionDirection(OrbitalSunlight.SUN_DIRECTION);
                var measured = OrbitalSunlight.localSun(OrbitalSunlight.surfaceFrame(system, body, 63, surface, time));
                assertEquals(0, expected.distanceTo(measured), 1e-12);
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
            if (OrbitalSunlight.inShadow(SYSTEM, orbit, time)) {
                dark++;
            }
        }
        double measured = dark * PERIOD / steps;
        double expected = 2 * Math.asin(EARTH.radius() / ORBIT_RADIUS) / (2 * Math.PI) * PERIOD;
        System.out.printf("70 km eclipse: %.3f s, analytic %.3f s%n", measured, expected);
        assertEquals(expected, measured, 1);
        assertFalse(OrbitalSunlight.intersectsSphere(0, EARTH.radius(), 0, EARTH.radius()));
        assertTrue(OrbitalSunlight.intersectsSphere(0, -EARTH.radius(), 0, EARTH.radius()));
        assertFalse(OrbitalSunlight.intersectsSphere(EARTH.radius(), -ORBIT_RADIUS, 0, EARTH.radius()));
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
        assertFalse(OrbitalSunlight.inShadow(system, earthOrbit, 0));
        assertTrue(OrbitalSunlight.inShadow(system, moonOrbit, 0));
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
        return OrbitalSunlight.inShadow(SYSTEM, orbit, seconds) ? 0 : 300;
    }
}
