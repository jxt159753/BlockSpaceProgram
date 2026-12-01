package io.github.jxt159753.blockspaceprogram.assembly;

import org.junit.Test;

import static org.junit.Assert.*;

public class FlightMilestonesTest {
    @Test
    public void liftoffRequiresGroundHistoryAndUpwardSpeed() {
        assertFalse(FlightMilestones.liftoff(false, true, 2));
        assertFalse(FlightMilestones.liftoff(true, false, 2));
        assertFalse(FlightMilestones.liftoff(true, true, 1));
        assertTrue(FlightMilestones.liftoff(true, true, 1.01));
    }

    @Test
    public void ascentRearmsOnlyBelowNinetyFivePercent() {
        var crossing = FlightMilestones.crossing(2_950, 3_050, 3_000, false, true);
        assertTrue(crossing.announce());
        assertTrue(crossing.blocked());
        assertTrue(FlightMilestones.crossing(3_050, 2_850, 3_000, true, true).blocked());
        assertFalse(FlightMilestones.crossing(2_950, 3_050, 3_000, true, true).announce());
        var reset = FlightMilestones.crossing(3_050, 2_849, 3_000, true, true);
        assertFalse(reset.announce());
        assertFalse(reset.blocked());
        assertTrue(FlightMilestones.crossing(2_849, 3_050, 3_000, reset.blocked(), true).announce());
    }

    @Test
    public void reentryNeedsARealDownwardCrossingAndRearmsAfterDescent() {
        assertFalse(FlightMilestones.crossing(Double.NaN, 3_950, 4_000, false, false).announce());
        assertFalse(FlightMilestones.crossing(3_950, 4_050, 4_000, false, false).announce());
        var reentry = FlightMilestones.crossing(4_050, 3_950, 4_000, false, false);
        assertTrue(reentry.announce());
        assertTrue(reentry.blocked());
        assertFalse(FlightMilestones.crossing(4_050, 3_950, 4_000, reentry.blocked(), false).announce());
        assertFalse(FlightMilestones.crossing(3_950, 3_799, 4_000, reentry.blocked(), false).blocked());
        var rapidDescent = FlightMilestones.crossing(4_050, 3_700, 4_000, false, false);
        assertTrue(rapidDescent.announce());
        assertFalse(rapidDescent.blocked());
    }

    @Test
    public void maxQNeedsAnAscentPeakAndAContinuousDrop() {
        var peak = FlightMilestones.MaxQ.EMPTY.sample(5_000, true, 0.05).sample(8_000, false, 0.05);
        assertEquals(0, peak.peak(), 0);
        peak = peak.sample(6_000, true, 0.05).sample(5_399, true, 0.8);
        assertFalse(peak.confirmed());
        peak = peak.sample(5_400, true, 0.1).sample(5_399, true, 0.8);
        assertFalse(peak.confirmed());
        peak = peak.sample(7_000, true, 0.05).sample(6_000, false, 0.99);
        assertFalse(peak.confirmed());
        peak = peak.sample(6_000, false, 0.01);
        assertTrue(peak.confirmed());
        assertEquals(7_000, peak.sample(8_000, true, 0.05).peak(), 0);
    }
}
