package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.RecoveryPlan;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture.*;
import static org.junit.Assert.*;

public class FlightStagingReadoutsTest {
    @BeforeClass
    public static void initialize() {
        bootstrap();
    }

    @Test
    public void showsTheLowestRatioAndSumsFuelAcrossActiveSegments() {
        var design = rocket();
        var half = FlightStagingReadouts.selectFuel(design, 0, bits(), bits(1, 2, 3), settings(), segments(280, 20, 30));
        assertEquals(0.5, half.fraction(), 0);
        assertEquals(330, half.currentFuel(), 0);
        var empty = FlightStagingReadouts.selectFuel(design, 0, bits(), bits(1, 2, 3), settings(), segments(280, 0, 30));
        assertEquals(0, empty.fraction(), 0);
        assertEquals(FlightInstrumentReadouts.WARNING, FlightInstrumentReadouts.resourceColor(empty.fraction(), FlightInstrumentReadouts.AMBER));
    }

    @Test
    public void skipsDamagedAndSwitchedOffEnginesButKeepsAnEnabledLimitedEngine() {
        var design = rocket();
        var coreOnly = FlightStagingReadouts.selectFuel(design, 0, bits(2), bits(1, 2, 3), setting(3, false, 100),
                segments(270, 0, 0));
        assertEquals(0.9, coreOnly.fraction(), 0);
        assertEquals(270, coreOnly.currentFuel(), 0);
        var limited = FlightStagingReadouts.selectFuel(design, 0, bits(2), bits(1, 2, 3), setting(3, true, 0), segments(270, 0, 0));
        assertEquals(0, limited.fraction(), 0);
    }

    @Test
    public void previewsTheNextIgnitionAndFallsBackIfThereIsNone() {
        var design = rocket();
        var beforeIgnition = FlightStagingReadouts.selectFuel(design, -1, bits(), bits(), settings(), segments(240, 30, 40));
        assertEquals(0.75, beforeIgnition.fraction(), 0);
        assertEquals(310, beforeIgnition.currentFuel(), 0);
        var upper = FlightStagingReadouts.selectFuel(design, 1, bits(), bits(1), setting(1, false, 100), segments(240, 0, 0));
        assertEquals(1, upper.fraction(), 0);
        assertEquals(0, upper.currentFuel(), 0);
        var noEngine = FlightStagingReadouts.selectFuel(design, 3, bits(0), bits(), settings(), segments(240, 0, 0));
        assertTrue(Double.isNaN(noEngine.fraction()));
    }

    @Test
    public void reserveMarkUsesTheDetachingSegmentsCapacityAndCommandHealth() {
        var rocket = recoverableRocket();
        var section = RecoveryPlan.sections(rocket).getFirst();
        var design = section.apply(rocket, new RecoveryPlan(RecoveryPlan.Target.HOME, 15));
        var fuel = List.of(new FuelTransfer.Segment(1, -1, List.of(0), 100, 100),
                new FuelTransfer.Segment(2, 1, List.of(1, 2), 30, 60));
        var readout = FlightStagingReadouts.selectFuel(design, 0, bits(), bits(0, 1, 2), settings(), fuel);
        assertEquals(List.of(new FlightStagingReadouts.Reserve(2, 0.5, 0.25)), readout.reserves());
        assertTrue(FlightStagingReadouts.selectFuel(design, 0, bits(2), bits(1), settings(), fuel).reserves().isEmpty());
        assertTrue(FlightStagingReadouts.selectFuel(design, 1, bits(), bits(1), settings(), fuel).reserves().isEmpty());
    }

    @Test
    public void formatsBurnTimesAndThrustToWeight() {
        assertEquals("0:09", FlightInstrumentReadouts.burnDuration(9));
        assertEquals("59:59", FlightInstrumentReadouts.burnDuration(3_599));
        assertEquals("1:00:00", FlightInstrumentReadouts.burnDuration(3_600));
        assertEquals("2:04:06", FlightInstrumentReadouts.burnDuration(7_446));
        assertEquals("1.40", FlightInstrumentReadouts.thrustToWeight(1.4));
    }
}
