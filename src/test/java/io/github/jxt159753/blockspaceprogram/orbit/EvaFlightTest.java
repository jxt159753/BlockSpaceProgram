package io.github.jxt159753.blockspaceprogram.orbit;

import static io.github.jxt159753.blockspaceprogram.orbit.EvaFlight.Access.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class EvaFlightTest {
    @Test
    public void distinguishesOrbitalCabinsLowGravityAndUnknownDimensions() {
        assertEquals(FREE, EvaFlight.access(true, true, true, Double.POSITIVE_INFINITY, 2));
        assertEquals(FREE, EvaFlight.access(true, false, false, Double.POSITIVE_INFINITY, 2));
        assertEquals(POWERED, EvaFlight.access(true, true, false, Double.POSITIVE_INFINITY, 2));
        assertEquals(POWERED, EvaFlight.access(false, true, false, 1.6, 2));
        assertEquals(POWERED, EvaFlight.access(false, true, false, 2, 2));
        assertEquals(NONE, EvaFlight.access(false, false, true, 9.8, 2));
        assertEquals(NONE, EvaFlight.access(false, false, false, Double.POSITIVE_INFINITY, 2));
    }

    @Test
    public void chargingBudgetAppliesAcrossCallsAndSimulations() {
        var input = new JetpackItem.Intake();
        assertEquals(20, input.receive(15, 90, 100, 20, true));
        assertEquals(13, input.receive(15, 13, 100, 20, false));
        assertEquals(7, input.receive(15, 90, 100, 20, true));
        assertEquals(7, input.receive(15, 90, 100, 20, false));
        assertEquals(0, input.receive(15, 1, 100, 20, false));
        assertEquals(4, input.receive(16, 90, 4, 20, false));
        assertEquals(0, input.receive(17, -1, 100, 20, false));
    }

    @Test
    public void loweredCapacityAndBadComponentsAreBounded() {
        assertEquals(200, JetpackItem.clamp(500, 200), 0);
        assertEquals(0, JetpackItem.clamp(Double.NaN, 36000), 0);
        assertEquals(0, JetpackItem.clamp(-3, 36000), 0);
    }
}
