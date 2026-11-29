package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ExhaustTrailTest {
    @Test
    public void fillsTheRouteAtMostOneBlockApartBeforeApplyingTheBudget() {
        assertEquals(1, ExhaustTrail.requestedParticles(0));
        assertEquals(1, ExhaustTrail.requestedParticles(1));
        assertEquals(2, ExhaustTrail.requestedParticles(1.01));
        assertEquals(21, ExhaustTrail.requestedParticles(20.5));
    }

    @Test
    public void budgetWidensThePuffsToCoverLongerSegments() {
        double distance = 32;
        double cappedSpacing = distance / ExhaustTrail.MAX_PER_TICK;
        assertTrue(ExhaustTrail.radius(1, distance, ExhaustTrail.MAX_PER_TICK) > cappedSpacing);
        assertTrue(ExhaustTrail.radius(2, 0.1, 1) > ExhaustTrail.radius(1, 0.1, 1));
    }
}
