package io.github.jxt159753.blockspaceprogram.client.tint;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ColorFitTest {
    @Test
    public void recoversIndependentRgbTransforms() {
        double[] moments = new double[ColorFit.MOMENT_COUNT];
        float[] gains = {0.5F, 1.5F, 0.25F};
        float[] offsets = {0.15F, -0.1F, 0.5F};
        for (double x : new double[]{0.2, 0.3, 0.4, 0.6}) {
            for (int channel = 0; channel < 3; channel++) {
                add(moments, channel, x, gains[channel] * x + offsets[channel]);
            }
            moments[15]++;
        }
        var fit = ColorFit.solve(moments);
        var channels = new ColorFit.Channel[]{fit.red(), fit.green(), fit.blue()};
        for (int channel = 0; channel < 3; channel++) {
            assertEquals(gains[channel], channels[channel].gain(), 1e-6);
            assertEquals(offsets[channel], channels[channel].offset(), 1e-6);
            assertEquals(0, channels[channel].rms(), 1e-6);
        }
    }

    @Test
    public void flatSkyUsesMeanOffsetAndReportsResidual() {
        double[] moments = new double[ColorFit.MOMENT_COUNT];
        add(moments, 0, 0.7, 0.2);
        add(moments, 0, 0.7, 0.4);
        moments[15] = 2;
        var channel = ColorFit.solve(moments).red();
        assertEquals(1, channel.gain(), 1e-6);
        assertEquals(-0.4, channel.offset(), 1e-6);
        assertEquals(0.1, channel.rms(), 1e-6);
    }

    @Test
    public void weightGoesToZeroWithVanillaTerrainAndSmoothingUsesElapsedTime() {
        assertEquals(0, ColorFit.strength(0), 0);
        assertEquals(0.5, ColorFit.strength(0.075), 1e-6);
        assertEquals(1, ColorFit.strength(0.3), 0);
        double remainingForOneFrame = 1 - ColorFit.smoothing(1.0 / 60, 0.35);
        assertEquals(Math.exp(-1), Math.pow(remainingForOneFrame, 21), 1e-9);
    }

    private static void add(double[] moments, int channel, double x, double y) {
        int base = channel * 4;
        moments[base] += x;
        moments[base + 1] += y;
        moments[base + 2] += x * x;
        moments[base + 3] += x * y;
        moments[12 + channel] += y * y;
    }
}
