package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.function.DoubleUnaryOperator;

/** Searches the squared separation along two predicted trajectories. */
final class OrbitalApproach {
    static final int SAMPLES = 720;
    static final int MAP_PREVIEW_SAMPLES = 180;

    private OrbitalApproach() {}

    static double closestTime(DoubleUnaryOperator separation, double from, double to, int steps) {
        if (from == to) {
            return from;
        }
        double step = (to - from) / steps;
        double best = from;
        double before = separation.applyAsDouble(from);
        double middle = separation.applyAsDouble(from + step);
        best = closer(separation, best, refine(separation, from, from + step));
        for (int i = 2; i <= steps; i++) {
            double time = from + step * i;
            double after = separation.applyAsDouble(time);
            if (middle <= before && middle <= after && (middle < before || middle < after)) {
                best = closer(separation, best, refine(separation, time - 2 * step, time));
            }
            before = middle;
            middle = after;
        }
        best = closer(separation, best, refine(separation, to - step, to));
        return closer(separation, best, to);
    }

    static double contactTime(DoubleUnaryOperator separation, double from, double contact, double radius) {
        double radiusSquared = radius * radius;
        if (separation.applyAsDouble(from) <= radiusSquared) {
            return from;
        }
        double lo = from;
        double hi = contact;
        double step = (hi - lo) / SAMPLES;
        for (int i = 1; i < SAMPLES; i++) {
            double seconds = from + i * step;
            if (separation.applyAsDouble(seconds) <= radiusSquared) {
                hi = seconds;
                break;
            }
            lo = seconds;
        }
        for (int i = 0; i < 24; i++) {
            double middle = (lo + hi) / 2;
            if (separation.applyAsDouble(middle) > radiusSquared) {
                lo = middle;
            } else {
                hi = middle;
            }
        }
        return hi;
    }

    private static double closer(DoubleUnaryOperator separation, double first, double second) {
        return separation.applyAsDouble(second) < separation.applyAsDouble(first) ? second : first;
    }

    private static double refine(DoubleUnaryOperator separation, double lo, double hi) {
        for (int i = 0; i < 20; i++) {
            double third = (hi - lo) / 3;
            if (separation.applyAsDouble(lo + third) < separation.applyAsDouble(hi - third)) {
                hi -= third;
            } else {
                lo += third;
            }
        }
        return (lo + hi) / 2;
    }
}
