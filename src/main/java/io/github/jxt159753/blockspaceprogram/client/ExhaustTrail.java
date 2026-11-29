package io.github.jxt159753.blockspaceprogram.client;

final class ExhaustTrail {
    static final float MIN_DENSITY = 0.03F;
    static final int MAX_PER_TICK = 4;

    private ExhaustTrail() {}

    static int requestedParticles(double distance) {
        return Math.max(1, (int) Math.ceil(distance));
    }

    static float radius(float engineSize, double distance, int count) {
        double spacing = distance / count;
        return (float) Math.max(0.6 * engineSize, 1.1 * spacing);
    }
}
