package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Comparator;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.*;

public class PadFlowTest {
    @Test
    public void smallDeficitsReleaseTheirShareInThisTick() {
        assertArrayEquals(new double[] {1.25, 1.25}, PadFlow.shares(2.5, new double[] {10, 10}), 0);
        assertArrayEquals(new double[] {0, 2, 0.5}, PadFlow.shares(2.5, new double[] {0, 10, 0.5}), 0);
        assertArrayEquals(new double[] {1, 2}, PadFlow.shares(50, new double[] {1, 2}), 0);
    }

    @Test
    public void distributeByHeadroomAndNeverOverfill() {
        double[] amounts = {0, 20, 40};
        PadFlow.distribute(amounts, new double[] {0, 30, 60}, 45);
        assertArrayEquals(new double[] {0, 35, 70}, amounts, 0);
        PadFlow.distribute(amounts, new double[] {0, 15, 30}, 100);
        assertArrayEquals(new double[] {0, 50, 100}, amounts, 0);
    }

    @Test
    public void fractionalTankAndRepeatedLaunchesConserveFuel() {
        for (double density : new double[] {1, 0.075, 3.75}) {
            int drawn = 0;
            double credit = 0;
            for (int launch = 0; launch < 10; launch++) {
                double need = 1300.1;
                for (int tick = 0; tick < 521; tick++) {
                    int request = PadFlow.request(2.5, need, density, credit);
                    drawn += request;
                    double used = Math.min(need, 2.5);
                    credit += request * density - used;
                    need -= used;
                    assertTrue(credit >= -1e-10 && credit < density + 1e-10);
                }
                assertEquals(0, need, 1e-10);
                assertEquals(0, PadFlow.request(2.5, 0, density, credit));
                assertEquals(1300.1 * (launch + 1), drawn * density - credit, 1e-8);
            }
        }
    }

    @Test
    public void preferMostContactThenSmallestCoordinate() {
        assertEquals("b", PadFlow.select(Map.of("a", 1, "b", 2, "c", 2), Comparator.naturalOrder()));
        assertNull(PadFlow.select(Map.<String, Integer>of(), Comparator.naturalOrder()));
    }
}
