package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RadialWheelTest {
    @Test
    public void topIsTheFirstSectorAndCentersMatchSelection() {
        for (int count : new int[]{3, 4, 10}) {
            assertEquals(0, RadialWheel.sector(0, -1, count));
            double halfStep = Math.PI / count;
            for (int index = 0; index < count; index++) {
                double angle = RadialWheel.angle(index, count);
                assertEquals(index, sectorAt(angle, count));
                assertEquals(index, sectorAt(angle - halfStep + 0.001, count));
                assertEquals(index, sectorAt(angle + halfStep - 0.001, count));
            }
        }
        assertEquals(5, RadialWheel.sector(0, 1, 10));
    }

    private static int sectorAt(double angle, int count) {
        return RadialWheel.sector(Math.cos(angle), Math.sin(angle), count);
    }
}
