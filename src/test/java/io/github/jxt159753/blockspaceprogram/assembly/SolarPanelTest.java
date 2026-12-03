package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SolarPanelTest {
    private static final double EPS = 1e-9;
    private static final PartSolarPanel.Performance DEFAULT = new PartSolarPanel.Performance(300, 3, 3, 2_000);

    @Test
    public void depthGridSeparatesTheTwoFacesAndWeightsPartialCells() {
        var grid = new AeroProjection.Grid();
        // A tank half a block wide shades the upper side of the first metre of the wing.
        grid.addBox(0, 4, 0, 4, 4, 2, 0, 0);
        var panel = new ShipSolarPanel(0, 0, new Vec3(0, 0.5, 0.5), Direction.EAST, Direction.UP, 1, DEFAULT);
        var exposure = panel.exposure(grid);
        assertEquals(5.0 / 6, exposure.positive(), EPS);
        assertEquals(1, exposure.negative(), EPS);
        double[] power = new double[6];
        exposure.addPower(panel, power);
        assertEquals(250, power[AeroProjection.Side.POS_Y.ordinal()], EPS);
        assertEquals(300, power[AeroProjection.Side.NEG_Y.ordinal()], EPS);
    }

    @Test
    public void deploymentAndReversalUseTheSameProgressAndStowInsideTheBlock() {
        double progress = 0;
        for (int tick = 0; tick < 59; tick++) {
            progress = SolarPanelDeployment.progress(progress, true, 0.05, 3);
        }
        assertTrue(progress < 1);
        assertEquals(1, SolarPanelDeployment.progress(progress, true, 0.05, 3), EPS);
        assertEquals(progress - 0.5, SolarPanelDeployment.progress(progress, false, 1.5, 3), EPS);
        var folded = SolarPanelDeployment.sections(0, 1, 3);
        var extended = SolarPanelDeployment.sections(1, 1, 3);
        for (int i = 0; i < 3; i++) {
            assertEquals(-0.5, folded.get(i).along(), EPS);
            assertEquals((i - 1) * 0.125, folded.get(i).normal(), EPS);
            assertEquals(i + 0.5, extended.get(i).along(), EPS);
            assertEquals(0, extended.get(i).normal(), EPS);
        }
    }

    @Test
    public void orbitPowerSamplesMidpointsAndCapsTheCount() {
        var calls = new AtomicInteger();
        assertEquals(100.025, SolarPanelDeployment.averagePower(100, 100.05, seconds -> {
            calls.incrementAndGet();
            return seconds;
        }), EPS);
        assertEquals(1, calls.getAndSet(0));
        assertEquals(50, SolarPanelDeployment.averagePower(0, 100, seconds -> {
            calls.incrementAndGet();
            return seconds;
        }), EPS);
        assertEquals(10, calls.getAndSet(0));
        assertEquals(2_500, SolarPanelDeployment.averagePower(0, 5_000, seconds -> {
            calls.incrementAndGet();
            return seconds;
        }), EPS);
        assertEquals(64, calls.get());
    }
}
