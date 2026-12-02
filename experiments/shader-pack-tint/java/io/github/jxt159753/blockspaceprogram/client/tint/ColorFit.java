package io.github.jxt159753.blockspaceprogram.client.tint;

/** Per-channel least squares in the color space of the composited framebuffer. */
record ColorFit(Channel red, Channel green, Channel blue) {
    static final int MOMENT_COUNT = 20;
    static final ColorFit IDENTITY = new ColorFit(Channel.IDENTITY, Channel.IDENTITY, Channel.IDENTITY);

    static ColorFit solve(double[] moments) {
        double count = moments[15];
        return new ColorFit(channel(moments, 0, count), channel(moments, 1, count), channel(moments, 2, count));
    }

    private static Channel channel(double[] moments, int color, double count) {
        int base = color * 4;
        double x = moments[base] / count;
        double y = moments[base + 1] / count;
        double varianceX = Math.max(0, moments[base + 2] / count - x * x);
        double covariance = moments[base + 3] / count - x * y;
        double varianceY = Math.max(0, moments[12 + color] / count - y * y);
        // Nearly constant sky colors only constrain the mean. Avoid an unstable slope there.
        double gain = varianceX < 1e-5 ? 1 : Math.clamp(covariance / varianceX, 0, 4);
        double offset = y - gain * x;
        double rms = Math.sqrt(Math.max(0, varianceY + gain * gain * varianceX - 2 * gain * covariance));
        return new Channel((float) gain, (float) offset, (float) rms);
    }

    ColorFit lerp(ColorFit target, double alpha) {
        return new ColorFit(red.lerp(target.red, alpha), green.lerp(target.green, alpha), blue.lerp(target.blue, alpha));
    }

    static float strength(double vanillaCoverage) {
        float t = (float) Math.clamp(vanillaCoverage / 0.15, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double smoothing(double elapsedSeconds, double timeConstantSeconds) {
        return -Math.expm1(-elapsedSeconds / timeConstantSeconds);
    }

    record Channel(float gain, float offset, float rms) {
        private static final Channel IDENTITY = new Channel(1, 0, 0);

        private Channel lerp(Channel target, double alpha) {
            return new Channel((float) (gain + alpha * (target.gain - gain)),
                    (float) (offset + alpha * (target.offset - offset)), target.rms);
        }
    }
}
