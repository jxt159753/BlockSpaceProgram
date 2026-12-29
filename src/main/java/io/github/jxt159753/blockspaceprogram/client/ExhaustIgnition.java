package io.github.jxt159753.blockspaceprogram.client;

import java.util.Arrays;
import java.util.BitSet;

/** Time each nozzle's startup independently of trail sampling and particle quality. */
final class ExhaustIgnition {
    private static final int DURATION = 12;
    private static final double MAX_HEIGHT = 8;
    private int[] firingTicks = new int[0];

    void tick(BitSet firing) {
        if (firing.length() > firingTicks.length) {
            firingTicks = Arrays.copyOf(firingTicks, firing.length());
        }
        for (int i = 0; i < firingTicks.length; i++) {
            firingTicks[i] = firing.get(i) ? Math.min(DURATION + 1, firingTicks[i] + 1) : 0;
        }
    }

    boolean justStarted(int engine) {
        return firingTicks[engine] == 1;
    }

    double steamCount(int engine, double impactCount, double distance, double density) {
        int age = firingTicks[engine] - 1;
        if (age < 0 || age >= DURATION || density < ExhaustTrail.MIN_DENSITY || distance >= MAX_HEIGHT) {
            return 0;
        }
        // Impact count already accounts for applied thrust and exhaust range.
        double burst = Math.min(28, 4 * impactCount);
        return burst * (1 - (double) age / DURATION) * (1 - distance / MAX_HEIGHT) * Math.sqrt(density);
    }
}
