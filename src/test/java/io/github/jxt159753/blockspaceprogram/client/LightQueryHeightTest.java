package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LightQueryHeightTest {
    @Test
    public void keepsPackedLimits() {
        assertEquals(-2048, LightQueryHeight.clamp(-2048));
        assertEquals(2047, LightQueryHeight.clamp(2047));
    }

    @Test
    public void clampsAbovePackedLimit() {
        assertEquals(2047, LightQueryHeight.clamp(2048));
        assertEquals(2047, LightQueryHeight.clamp(4095));
        assertEquals(2047, LightQueryHeight.clamp(4096));
        assertEquals(2047, LightQueryHeight.clamp(6063));
    }

    @Test
    public void clampsBelowPackedLimit() {
        assertEquals(-2048, LightQueryHeight.clamp(-2049));
    }
}
