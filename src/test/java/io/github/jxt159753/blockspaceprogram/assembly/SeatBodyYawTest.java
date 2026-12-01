package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SeatBodyYawTest {
    @Test
    public void facesTheSeatForwardThroughBothLimits() {
        assertEquals(30, SeatBodyYaw.resolve(30, -55), 0);
        assertEquals(30, SeatBodyYaw.resolve(30, 115), 0);
        assertEquals(29, SeatBodyYaw.resolve(30, -56), 0);
        assertEquals(31, SeatBodyYaw.resolve(30, 116), 0);
    }

    @Test
    public void usesTheShortestTurnAcrossTheYawSeam() {
        assertEquals(181, SeatBodyYaw.resolve(-179, 179), 0);
        assertEquals(-181, SeatBodyYaw.resolve(179, -179), 0);
        assertEquals(-185, SeatBodyYaw.resolve(170, -100), 0);
        assertEquals(185, SeatBodyYaw.resolve(-170, 100), 0);
        assertEquals(265, SeatBodyYaw.resolve(0, 180), 0);
        assertEquals(-95, SeatBodyYaw.resolve(0, -180), 0);
    }
}
