package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.LandingPrediction.Environment;
import org.junit.Test;

import static org.junit.Assert.*;

public class LandingPredictionTest {
    private static final Environment VACUUM = new Environment(63, 320, 6063, y -> 9.8, y -> 0, (x, z) -> 63);

    @Test
    public void vacuumCoastInterpolatesTheGroundCrossing() {
        var impact = LandingPrediction.predict(VACUUM, -100, 3063, 25, 200, 41, -30, 0.02);
        assertNotNull(impact);
        double time = (41 + Math.sqrt(41 * 41 + 2 * 9.8 * 3000)) / 9.8;
        assertTrue(Math.hypot(impact.x() - (200 * time - 100), impact.z() - (25 - 30 * time)) < 1);
        assertEquals(time, impact.seconds(), 0.005);
        assertEquals(63, impact.y(), 0);
        assertFalse(impact.estimated());
    }

    @Test
    public void predictionDensityMatchesFlightAtBothBoundariesAndBetweenThem() {
        for (var planet : new PlanetFlightProperties[]{
                new PlanetFlightProperties(63, 60000, 9.8, 1.225, 4000, 1000),
                new PlanetFlightProperties(-15, 45000, 9.8, 0.6, 2000, 50000),
                new PlanetFlightProperties(0, 6000, 1.6, 0, 0, 1)}) {
            var density = planet.densityProfile();
            double top = planet.seaLevel() + planet.atmosphereTop();
            for (double y : new double[]{planet.seaLevel() - 1, planet.seaLevel(), 100, 1800, Math.nextDown(top), top, top + 1}) {
                assertEquals(planet.seaLevelDensity() * planet.relativeDensityAt(y), density.applyAsDouble(y), 0);
            }
        }
    }

    @Test
    public void quarterSecondStepMatchesFineAtmosphericPrediction() {
        var planet = new PlanetFlightProperties(63, 60000, 9.8, 1.225, 4000, 1000);
        var air = new Environment(63, 320, 6063, planet::gravityAt,
                planet.densityProfile(), (x, z) -> 63);
        for (double ratio : new double[]{0.001, 0.01, 0.04, 0.1}) {
            var coarse = LandingPrediction.predict(air, 0, 3063, 0, 160, 0, -120, ratio);
            var fine = LandingPrediction.integrate(air, 0, 3063, 0, 160, 0, -120, ratio, 0.01);
            assertNotNull(coarse);
            assertNotNull(fine);
            assertTrue(Math.hypot(coarse.x() - fine.x(), coarse.z() - fine.z()) < 0.01 * Math.hypot(fine.x(), fine.z()));
            assertEquals(fine.seconds(), coarse.seconds(), fine.seconds() * 0.01);
            assertTrue(coarse.x() < 160 * coarse.seconds());
        }
    }

    @Test
    public void missingColumnsUseSeaLevelAndMarkThePrediction() {
        var terrain = new Environment(40, 320, 6063, y -> 9.8, y -> 0, (x, z) -> x > 10 ? Double.NaN : 100);
        var far = LandingPrediction.predict(terrain, 0, 150, 0, 40, -5, 0, 0);
        assertNotNull(far);
        assertTrue(far.estimated());
        assertEquals(40, far.y(), 0);
        var near = LandingPrediction.predict(terrain, 0, 150, 0, 1, -5, 0, 0);
        assertNotNull(near);
        assertFalse(near.estimated());
        assertEquals(100, near.y(), 0);
        assertTrue(near.seconds() < far.seconds());
    }

    @Test
    public void respectsHandoffAndTimeLimits() {
        assertNull(LandingPrediction.predict(VACUUM, 0, 6064, 0, 0, -50, 0, 0));
        assertNull(LandingPrediction.predict(VACUUM, 0, 6000, 0, 0, 100, 0, 0));
        var drift = new Environment(0, 320, Double.POSITIVE_INFINITY, y -> 0, y -> 0, (x, z) -> 0);
        assertNull(LandingPrediction.predict(drift, 0, 601, 0, 0, -1, 0, 0));
        var impact = LandingPrediction.predict(drift, 0, 600, 0, 0, -1, 0, 0);
        assertNotNull(impact);
        assertEquals(600, impact.seconds(), 0);
    }

    @Test
    public void highDragCannotReverseHorizontalMotion() {
        var dense = new Environment(0, 320, 6063, y -> 9.8, y -> 2, (x, z) -> 0);
        var impact = LandingPrediction.predict(dense, 0, 12, 0, 400, -40, 0, 0.1);
        assertNotNull(impact);
        assertTrue(impact.x() > 0);
        assertTrue(impact.x() < 400 * impact.seconds());
    }
}
