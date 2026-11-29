package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class AscentSkyTest {
    @Test public void globeFadesBeforeTheFarPlaneInEitherDirection() {
        for (int distance : new int[] {192, 512}) {
            assertEquals(0, AscentSky.globeOpacity(-20, distance, Double.NaN), 0);
            assertEquals(0, AscentSky.globeOpacity(0.25 * distance, distance, 0), 0);
            assertEquals(0.5, AscentSky.globeOpacity(1.5 * distance, distance, 1000), 1e-6);
            assertEquals(1, AscentSky.globeOpacity(2.75 * distance, distance, 1000), 0);
            assertEquals(0, AscentSky.nadirOpacity(0.25 * distance, distance), 0);
            assertEquals(0.5, AscentSky.nadirOpacity(0.75 * distance, distance), 0);
            assertEquals(1, AscentSky.nadirOpacity(1.25 * distance, distance), 0);
            for (int y = 301; y <= 340; y++) {
                assertTrue(Math.abs(AscentSky.globeOpacity(y - 63, distance, 129)
                        - AscentSky.globeOpacity(y - 64, distance, 129)) < 0.01);
            }
        }
        assertEquals(1, AscentSky.globeOpacity(2.75 * 1.5 * 129, 512, 129), 0);
        assertEquals(0.25, AscentSky.skyDensity(0.25F, 0), 0);
        assertEquals(0.1875, AscentSky.skyDensity(0.25F, 0.5F), 0);
        assertEquals(0.125, AscentSky.skyDensity(0.25F, 1), 0);
    }

    @Test public void terrainStaysInFrontOfFogUntilClipped() {
        for (int distance : new int[] {192, 512}) {
            assertEquals(0, AscentSky.fogOffset(0, distance, 4000), 0);
            for (int h = distance; h <= 4 * distance; h += 16) {
                assertTrue(distance * 0.9 + AscentSky.fogOffset(h, distance, 4000) > h);
            }
            assertTrue(AscentSky.fogOffset(4000, distance, 4000) >= 4 * distance);
        }
        assertEquals(1, AscentSky.fogColorWeight(0, 4000), 0);
        assertEquals(0, AscentSky.fogColorWeight(4000, 4000), 0);
    }

    @Test public void cloudsFadeAcrossTheLayerEvenInAShallowAtmosphere() {
        assertEquals(1, AscentSky.cloudOpacity(0, 129, 192, 4000), 0);
        assertTrue(AscentSky.cloudOpacity(129, 129, 192, 4000) < 0.1);
        assertEquals(0, AscentSky.cloudOpacity(151, 129, 192, 4000), 0);
        assertTrue(AscentSky.cloudOpacity(69, 128, 512, 100) > 0);
        assertEquals(0, AscentSky.cloudOpacity(95, 128, 512, 100), 0);
        assertEquals(0, AscentSky.cloudOpacity(0, Double.NaN, 512, 4000), 0);
    }
}
