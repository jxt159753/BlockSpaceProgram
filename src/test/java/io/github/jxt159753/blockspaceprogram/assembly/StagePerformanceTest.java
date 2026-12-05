package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture.*;
import static org.junit.Assert.*;

public class StagePerformanceTest {
    @BeforeClass
    public static void initialize() {
        bootstrap();
    }

    @Test
    public void fullTanksMatchAssemblyWithIndependentBoosters() {
        var design = rocket();
        var assembly = StagePerformance.calculate(design);
        assertEquals(assembly, StagePerformance.calculateRemaining(design, -1, segments(300, 40, 40), 0,
                bits(), bits(), settings()));
        assertEquals(assembly, StagePerformance.calculateRemaining(design, 0, segments(300, 40, 40), 0,
                bits(), bits(1, 2, 3), settings()));
        assertEquals(5, assembly.getFirst().burnTime(), 1e-9);
        assertEquals(1_000 * Math.log(900.0 / 780), assembly.getFirst().deltaV(), 1e-9);
        assertEquals(32.5, assembly.get(1).burnTime(), 1e-9);
        assertEquals(24_000 / (900 * 1.6), assembly.getFirst().thrustToWeight(1.6), 1e-9);
    }

    @Test
    public void halfEmptyAndDrainedBoostersLeaveCoreFuelForTheNextStage() {
        var design = rocket();
        var half = StagePerformance.calculateRemaining(design, 0, segments(280, 20, 20), 0, bits(), bits(1, 2, 3), settings());
        assertEquals(2.5, half.getFirst().burnTime(), 1e-9);
        assertEquals(1_000 * Math.log(840.0 / 780), half.getFirst().deltaV(), 1e-9);
        var drained = StagePerformance.calculateRemaining(design, 0, segments(260, 0, 0), 0, bits(), bits(1, 2, 3), settings());
        assertEquals(0, drained.getFirst().burnTime(), 0);
        assertEquals(0, drained.getFirst().deltaV(), 0);
        assertEquals(8_000, drained.getFirst().thrust().length(), 0);
        assertEquals(half.get(1), drained.get(1));

        var separated = new ShipDesign(design.nodes().subList(0, 2), List.of(link(0, 1, 2)), design.stageCount());
        var core = StagePerformance.calculateRemaining(separated, 1, List.of(segment(0, 120, 120), segment(1, 260, 300)),
                0, bits(), bits(1), settings());
        assertEquals(drained.subList(1, 4), core);
        assertTrue(StagePerformance.calculateRemaining(separated, 1, segments(260, 0, 0), 0, bits(), bits(1), settings()).isEmpty());
    }

    @Test
    public void enabledSettingsDamageAndDockedIgnitionAffectThrust() {
        var design = rocket();
        var off = StagePerformance.calculateRemaining(design, 0, segments(280, 20, 20), 0,
                bits(), bits(1, 2, 3), setting(1, false, 100));
        assertEquals(16_000, off.getFirst().thrust().length(), 0);
        assertEquals(0, off.get(1).burnTime(), 0);
        assertEquals(1_000 * Math.log(840.0 / 800), off.getFirst().deltaV(), 1e-9);
        var docked = StagePerformance.calculateRemaining(design, 0, segments(280, 20, 20), 0,
                bits(), bits(0, 1, 2, 3), setting(1, true, 50));
        assertEquals(28_000, docked.getFirst().thrust().length(), 0);

        var damagedSegments = List.of(segment(0, 120, 120), segment(1, 280, 300), segment(2, 0, 0), segment(3, 20, 40));
        var damaged = StagePerformance.calculateRemaining(design, 0, damagedSegments, 0,
                bits(2), bits(1, 2, 3), settings()).getFirst();
        assertEquals(16_000, damaged.thrust().length(), 0);
        assertEquals(820, damaged.wetMass(), 0);
    }

    @Test
    public void electricStageUsesTheSharedChargeAndStopsAtDepletion() {
        var design = new ShipDesign(List.of(node(120, 0, 100, 0), node(0, 1_000, 0, -1)), List.of(link(0, 1, -1)), 1);
        var fuel = List.of(new FuelTransfer.Segment(1, -1, List.of(0, 1), 120, 120));
        var full = StagePerformance.calculateRemaining(design, -1, fuel, 1_000, bits(), bits(), settings());
        assertEquals(StagePerformance.calculate(design), full);
        var half = StagePerformance.calculateRemaining(design, 0, fuel, 500, bits(), bits(0), settings()).getFirst();
        assertEquals(5, half.burnTime(), 1e-9);
        assertEquals(1_000 * Math.log(320.0 / 280), half.deltaV(), 1e-9);
        var empty = StagePerformance.calculateRemaining(design, 0, fuel, 0, bits(), bits(0), settings()).getFirst();
        assertEquals(0, empty.thrust().length(), 0);
        assertEquals(0, empty.deltaV(), 0);
    }
}
