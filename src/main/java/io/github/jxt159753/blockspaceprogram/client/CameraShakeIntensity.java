package io.github.jxt159753.blockspaceprogram.client;

import java.util.function.DoubleBinaryOperator;

/** Independent amplitudes of engine vibration and aerodynamic buffeting, in degrees of roll. */
record CameraShakeIntensity(double engine, double airflow) {
    static final CameraShakeIntensity NONE = new CameraShakeIntensity(0, 0);
    static final long BLAST_DURATION_MILLIS = 420;
    private static final double ENGINE_RANGE = 64;

    static CameraShakeIntensity crew(double acceleration, double dynamicPressure) {
        return new CameraShakeIntensity(response(acceleration, 15, 0.24), response(dynamicPressure, 8_000, 0.45));
    }

    static double weightedThrust(double thrust, double distance) {
        return thrust * falloff(distance, ENGINE_RANGE);
    }

    static CameraShakeIntensity observer(double weightedThrust) {
        return weightedThrust > 0 ? new CameraShakeIntensity(response(weightedThrust, 40_000, 0.7), 0) : NONE;
    }

    CameraShakeIntensity approach(CameraShakeIntensity target, long elapsedMillis) {
        if (elapsedMillis <= 0 || equals(target)) {
            return this;
        }
        // Pressure normally arrives every four ticks. Let it settle more slowly than ignition and cutoff.
        return new CameraShakeIntensity(smooth(engine, target.engine, elapsedMillis, 80),
                smooth(airflow, target.airflow, elapsedMillis, 200));
    }

    private static double smooth(double current, double target, long elapsedMillis, double timeConstantMillis) {
        double next = target + (current - target) * Math.exp(-elapsedMillis / timeConstantMillis);
        return target == 0 && next < 0.001 ? 0 : next;
    }

    double roll(long elapsedMillis, double impulse, DoubleBinaryOperator noise) {
        // Separate noise slices keep slow buffeting from amplifying every engine vibration.
        double vibration = engine + impulse;
        double degrees = vibration > 0 ? vibration * noise.applyAsDouble(elapsedMillis / 95.0, 0) : 0;
        if (airflow > 0) {
            degrees += airflow * noise.applyAsDouble(elapsedMillis / 260.0, 17);
        }
        return degrees;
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
