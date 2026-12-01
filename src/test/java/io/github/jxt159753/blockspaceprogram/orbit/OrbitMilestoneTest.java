package io.github.jxt159753.blockspaceprogram.orbit;

import org.junit.Test;

import static org.junit.Assert.*;

public class OrbitMilestoneTest {
    @Test
    public void periapsisMustBeAboveTheThresholdInAltitude() {
        assertTrue(OrbitMilestone.detect(60_000, 63_999, 68_000, 4_000).isEmpty());
        assertTrue(OrbitMilestone.detect(60_000, 64_000, 68_000, 4_000).isEmpty());
        var orbit = OrbitMilestone.detect(60_000, 64_001, 68_000, 4_000).orElseThrow();
        assertEquals(4_001, orbit.periapsisAltitude(), 0);
        assertEquals(8_000, orbit.apoapsisAltitude(), 0);
    }

    @Test
    public void vacuumUsesTheDescentHeight() {
        assertTrue(OrbitMilestone.detect(12_000, 12_999, 14_000, 1_000).isEmpty());
        var orbit = OrbitMilestone.detect(12_000, 13_001, 14_000, 1_000).orElseThrow();
        assertEquals(1_001, orbit.periapsisAltitude(), 0);
        assertEquals(2_000, orbit.apoapsisAltitude(), 0);
        assertTrue(OrbitMilestone.detect(12_000, 14_000, 14_000, Double.POSITIVE_INFINITY).isEmpty());
    }

    @Test
    public void escapeWithPeriapsisAboveTheAtmosphereDoesNotQualify() {
        assertTrue(OrbitMilestone.detect(60_000, 65_750, Double.POSITIVE_INFINITY, 4_000).isEmpty());
    }
}
