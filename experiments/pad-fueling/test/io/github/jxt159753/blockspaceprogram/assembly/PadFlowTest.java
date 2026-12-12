package io.github.jxt159753.blockspaceprogram.assembly;

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class PadFlowTest {
    @Test
    public void meteringRespectsFluidDensityAndDoesNotBankUnusedTicks() {
        var flow = new PadFlow();
        int total = 0;
        for (int tick = 0; tick < 20; tick++) total += flow.offer(50, 2, 500);
        assertEquals(25, total);
        assertEquals(2, flow.offer(50, 1, 20));
        assertEquals(0, flow.offer(50, 1, 0));
        assertEquals(2, flow.offer(50, 1, 20));
    }

    @Test
    public void aNearlyFullShipReleasesTheBalanceImmediately() {
        assertArrayEquals(new double[]{1, 4.5, 0, 4.5}, PadFlow.shares(10, new double[]{1, 9, 0, 8}), 1e-9);
        assertArrayEquals(new double[]{1, 0, 2}, PadFlow.shares(10, new double[]{1, 0, 2}), 1e-9);
    }

    @Test
    public void stagesShareByShortfallAndNeverOverflow() {
        double[] amounts = {80, 20, 0};
        double[] capacities = {100, 100, 0};
        PadFlow.distribute(amounts, capacities, 25);
        assertArrayEquals(new double[]{85, 40, 0}, amounts, 1e-9);
        PadFlow.distribute(amounts, capacities, 100);
        assertArrayEquals(capacities, amounts, 1e-9);
    }
}
