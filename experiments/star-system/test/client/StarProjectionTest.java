package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import io.github.jxt159753.blockspaceprogram.orbit.StarScaleTest;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class StarProjectionTest {
    private static final double TAU = 2 * Math.PI;

    @Test
    public void trackMovingCameraWithFixedLocalGeometry() throws IOException {
        var marker = new OrbitVector(0.311, -0.659, 1.703);
        var camera = OrbitalRegion.ORIGIN.add(0.31, -0.57, 1.24);
        var centered = projection(OrbitVector.ZERO).project(marker);
        for (String scale : List.of("A", "B")) {
            var system = StarScaleTest.system(scale, 0, 0);
            var orbit = system.body(OrbitalSystem.MOTHER_PLANET).orbit().elements();
            double year = orbit.period(system.root().gravitationalParameter());
            var reference = new Orbit(StarScaleTest.STAR, OrbitElements.fromSemiMajorAxis(
                    orbit.semiMajorAxis(), 0, 0, 0, Math.PI, 0, 0));
            var region = new OrbitalView(ResourceLocation.parse("blockspaceprogram:orbital_space"),
                    OrbitalRegion.ORIGIN, Optional.of(reference));
            double map = 0, sky = 0;
            for (int step = 0; step < 4096; step++) {
                double time = year * step / 4096;
                var world = system.absoluteState(reference, time).position();
                var center = OrbitalMapOrbits.vector(world);
                var screen = projection(center).project(center.add(marker));
                map = Math.max(map, Math.hypot(screen.x() - centered.x(), screen.y() - centered.y()));
                var viewer = PlanetSkyProjection.inOrbit(system, region, camera, time);
                // A nearby feature 10 m in front of a 70-degree vertical camera.
                var point = world.add(OrbitalRegion.toInertial(new Vec3(1.72, -1.34, 11.24)));
                var local = viewer.toLocal(point.subtract(viewer.position()));
                double px = Math.hypot(local.x / local.z - 0.141, local.y / local.z + 0.077)
                        * 540 / Math.tan(Math.toRadians(35));
                sky = Math.max(sky, px);
            }
            assertTrue(Math.max(map, sky) < 0.0001);
            System.out.printf(Locale.ROOT, "%s: peak map %.9f px, sky %.9f px%n", scale, map, sky);
        }
    }

    private static OrbitalMapViewport projection(OrbitVector focus) {
        return OrbitalMapViewport.lookingAt(1920, 1080, focus, 40, -0.3, 0.18, List.of());
    }

    @Test
    public void measureSolarDayAgainstUniformAndEasedVanillaTime() throws IOException {
        for (String scale : List.of("A", "B")) {
            measureDay(scale, 0, 0);
            measureDay(scale, 0.05, 5);
        }
    }

    private static void measureDay(String scale, double e, double tiltDegrees) throws IOException {
        var system = StarScaleTest.system(scale, e, Math.toRadians(tiltDegrees));
        var mother = system.body(OrbitalSystem.MOTHER_PLANET);
        double year = mother.orbit().elements().period(system.root().gravitationalParameter());
        double maxClock = 0, maxVanilla = 0, maxShader = 0;
        for (long tick = 0; tick <= (long) (20 * year); tick += 20) {
            double time = tick / 20.0;
            var frame = PlanetFrame.atDimension(system, mother, 63, new Vec3(0, 63, 0), time);
            // Parallel rays, with direction now given by the star instead of a constant.
            var star = system.bodyState(mother.id(), time).position().scale(-1).normalize();
            Vec3 sun = frame.toDimensionDirection(star);
            maxClock = Math.max(maxClock, clockError(sun, time));
            double actual = PlanetSkyProjection.solarAngle(sun);
            maxVanilla = Math.max(maxVanilla, Math.abs(Math.IEEEremainder(actual - vanillaAngle(tick), 1)) * 360);
            long remapped = PlanetSkyProjection.vanillaDayTime(tick, sun);
            maxShader = Math.max(maxShader, Math.abs(Math.IEEEremainder(actual - vanillaAngle(remapped), 1)) * 360);
        }
        System.out.printf(Locale.ROOT, "%s e=%.2f i=%.1f: clock max %.9f s, vanilla %.6f deg, remapped %.6f deg%n",
                scale, e, tiltDegrees, maxClock, maxVanilla, maxShader);
        if (e == 0) assertTrue(maxClock < 0.000001);
        else assertTrue(maxClock > 15 && maxClock < 21);
        assertTrue(maxShader < 0.01);
    }

    @Test
    public void seededOrbitsNeedAnInitialMeridianOffset() throws IOException {
        var system = StarScaleTest.seeded("A", 456);
        var home = system.body(OrbitalSystem.MOTHER_PLANET);
        var elements = home.orbit().elements();
        // Align the mean longitude to the reference sunrise at the prime meridian.
        double mean = elements.meanAnomalyAtEpoch() + elements.argumentOfPeriapsis()
                + elements.longitudeOfAscendingNode();
        double origin = (mean / TAU + 0.25) * home.worldWidth();
        double year = elements.period(system.root().gravitationalParameter());
        double raw = 0;
        double aligned = 0;
        for (int t = 0; t <= year; t++) {
            Vec3 star = system.bodyState(home.id(), t).position().scale(-1).normalize();
            var zero = PlanetFrame.atDimension(system, home, 63, new Vec3(0, 63, 0), t);
            var adjusted = PlanetFrame.atDimension(system, home, 63, new Vec3(origin, 63, 0), t);
            raw = Math.max(raw, clockError(zero.toDimensionDirection(star), t));
            aligned = Math.max(aligned, clockError(adjusted.toDimensionDirection(star), t));
        }
        assertTrue(aligned < 21);
        System.out.printf(Locale.ROOT, "A seed 456: max mean clock error before %.6f s; aligned %.6f s%n", raw, aligned);
    }

    private static double clockError(Vec3 sun, double seconds) {
        return Math.abs(Math.IEEEremainder(Math.atan2(sun.y, sun.x) / TAU - seconds / 1200, 1)) * 1200;
    }

    private static double vanillaAngle(long tick) {
        double t = tick / 24000.0 - 0.25;
        t -= Math.floor(t);
        return (2 * t + (1 - Math.cos(t * Math.PI)) / 2) / 3;
    }
}
