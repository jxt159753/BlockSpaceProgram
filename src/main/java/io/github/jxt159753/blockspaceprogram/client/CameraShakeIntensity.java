package io.github.jxt159753.blockspaceprogram.client;

/** Converts flight and explosion signals to maximum camera roll in degrees. */
final class CameraShakeIntensity {
    static final long BLAST_DURATION_MILLIS = 420;
    private static final double ENGINE_RANGE = 64;

    private CameraShakeIntensity() {}

    static double crew(double acceleration, double dynamicPressure) {
        return response(acceleration, 15, 0.7) + response(dynamicPressure, 8_000, 1.1);
    }

    static double weightedThrust(double thrust, double distance) {
        return thrust * falloff(distance, ENGINE_RANGE);
    }

    static double observer(double weightedThrust) {
        return response(weightedThrust, 40_000, 0.7);
    }

    static double explosion(double radius, double distance) {
        return radius > 0 ? response(radius, 3, 2.2) * falloff(distance, 8 * radius) : 0;
    }

    static double blastEnvelope(long elapsedMillis) {
        double attack = Math.min(1, elapsedMillis / 40.0);
        double decay = Math.max(0, 1 - elapsedMillis / (double) BLAST_DURATION_MILLIS);
        return attack * attack * (3 - 2 * attack) * decay * decay;
    }

    private static double response(double value, double halfIntensity, double maxDegrees) {
        return value > 0 ? maxDegrees / (1 + halfIntensity / value) : 0;
    }

    private static double falloff(double distance, double range) {
        double weight = Math.max(0, 1 - distance / range);
        return weight * weight;
    }
}
