package io.github.jxt159753.blockspaceprogram.client;

final class ExhaustImpact {
    private static final double REFERENCE_THRUST = 160_000;
    private static final double MAX_RANGE = 24;
    private static final double MAX_PARTICLES_PER_OUTLET = 22;

    private ExhaustImpact() {}

    static double range(double thrust, double throttle) {
        return MAX_RANGE * strength(thrust, throttle);
    }

    static double particleCount(double thrust, double throttle, double distance, double density) {
        double strength = strength(thrust, throttle);
        double range = MAX_RANGE * strength;
        if (distance >= range) {
            return 0;
        }
        double falloff = 1 - distance / range;
        double densityFactor = 0.45 + 0.55 * Math.clamp(density, 0, 1);
        return MAX_PARTICLES_PER_OUTLET * strength * falloff * densityFactor;
    }

    private static double strength(double thrust, double throttle) {
        double effectiveThrust = thrust * Math.clamp(throttle, 0, 1);
        return Math.sqrt(Math.clamp(effectiveThrust / REFERENCE_THRUST, 0, 1));
    }
}
