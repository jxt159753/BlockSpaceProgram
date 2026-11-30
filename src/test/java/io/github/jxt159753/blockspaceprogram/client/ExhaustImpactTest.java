package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ExhaustImpactTest {
    private static final double EPSILON = 1e-9;

    @Test
    public void rangeUsesAppliedThrustAndCapsAtTwentyFourBlocks() {
        assertEquals(0, ExhaustImpact.range(0, 1), EPSILON);
        assertEquals(0, ExhaustImpact.range(160_000, 0), EPSILON);
        assertEquals(6, ExhaustImpact.range(40_000, 0.25), EPSILON);
        assertEquals(12, ExhaustImpact.range(40_000, 1), EPSILON);
        assertEquals(12, ExhaustImpact.range(160_000, 0.25), EPSILON);
        assertEquals(24, ExhaustImpact.range(160_000, 1), EPSILON);
        assertEquals(24, ExhaustImpact.range(640_000, 1), EPSILON);
    }

    @Test
    public void countIncreasesWithThrustAndThrottleAndFallsWithDistance() {
        double baseline = ExhaustImpact.particleCount(40_000, 0.5, 4, 1);
        assertTrue(baseline > 0);
        assertTrue(ExhaustImpact.particleCount(80_000, 0.5, 4, 1) > baseline);
        assertTrue(ExhaustImpact.particleCount(40_000, 1, 4, 1) > baseline);
        assertTrue(ExhaustImpact.particleCount(40_000, 0.5, 2, 1) > baseline);
        assertEquals(0, ExhaustImpact.particleCount(40_000, 1, 12, 1), EPSILON);
        assertEquals(0, ExhaustImpact.particleCount(40_000, 1, 13, 1), EPSILON);
        assertEquals(0, ExhaustImpact.particleCount(40_000, 0, 0, 1), EPSILON);
    }

    @Test
    public void vacuumStillProducesDustAtALowerRate() {
        assertEquals(22, ExhaustImpact.particleCount(160_000, 1, 0, 1), EPSILON);
        assertEquals(15.95, ExhaustImpact.particleCount(160_000, 1, 0, 0.5), EPSILON);
        assertEquals(9.9, ExhaustImpact.particleCount(160_000, 1, 0, 0), EPSILON);
    }
}
