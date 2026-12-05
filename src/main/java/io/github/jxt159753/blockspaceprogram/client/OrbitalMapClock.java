package io.github.jxt159753.blockspaceprogram.client;

/** Keeps the map animation moving between server clock updates at normal speed. */
final class OrbitalMapClock {
    private static final double MAX_RATE_CORRECTION = 0.125;
    private static final double MAX_PHASE_ERROR_SECONDS = 2;
    private static final double PHASE_CORRECTION_SECONDS = 1;

    private double seconds = Double.NaN;
    private double lastFrame;
    private double lastServerTime;

    void reset() {
        seconds = Double.NaN;
    }

    double update(double now, double frameSeconds, boolean normalSpeed) {
        if (!normalSpeed) {
            reset();
            return now;
        }
        double elapsed = frameSeconds - lastFrame;
        double predicted = seconds + elapsed;
        double error = now - predicted;
        if (Double.isNaN(seconds) || Math.abs(now - lastServerTime) > MAX_PHASE_ERROR_SECONDS) {
            seconds = now;
        } else {
            // Clock packets can arrive early or late. Correct their phase without stepping the scene.
            double rate = Math.clamp(error / PHASE_CORRECTION_SECONDS, -MAX_RATE_CORRECTION, MAX_RATE_CORRECTION);
            double next = predicted + elapsed * rate;
            // A stalled clock can stop the animation, but must not rewind it.
            seconds = Math.clamp(next, seconds, Math.max(seconds, now + MAX_PHASE_ERROR_SECONDS));
        }
        lastFrame = frameSeconds;
        lastServerTime = now;
        return seconds;
    }
}
