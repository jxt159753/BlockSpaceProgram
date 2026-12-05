package io.github.jxt159753.blockspaceprogram.client;

import java.util.ArrayDeque;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Fits recent velocity vectors, returning the intercept at the newest sample and the slope. */
final class VelocityFit {
    private static final int WINDOW = 5;

    private final ArrayDeque<Sample> samples = new ArrayDeque<>(WINDOW);
    private final Vector3d fitted = new Vector3d();
    private final Vector3d slope = new Vector3d();

    void clear() {
        samples.clear();
    }

    void add(double time, Vector3dc velocity) {
        if (!samples.isEmpty() && time <= samples.getLast().time()) {
            samples.clear();
        }
        if (samples.size() == WINDOW) {
            samples.removeFirst();
        }
        samples.addLast(new Sample(time, new Vector3d(velocity)));
        if (samples.size() == 1) {
            fitted.set(velocity);
            return;
        }

        // Center the clock on the latest sample so the fitted intercept is the requested velocity.
        double timeSum = 0;
        double timeSquaredSum = 0;
        var velocitySum = new Vector3d();
        var timeVelocitySum = new Vector3d();
        for (var sample : samples) {
            double elapsed = sample.time() - time;
            timeSum += elapsed;
            timeSquaredSum += elapsed * elapsed;
            velocitySum.add(sample.velocity());
            timeVelocitySum.fma(elapsed, sample.velocity());
        }
        double denominator = samples.size() * timeSquaredSum - timeSum * timeSum;
        fitted.set(velocitySum).mul(timeSquaredSum).fma(-timeSum, timeVelocitySum).div(denominator);
        slope.set(timeVelocitySum).mul(samples.size()).fma(-timeSum, velocitySum).div(denominator);
    }

    @Nullable
    Vector3dc velocity() {
        return samples.isEmpty() ? null : fitted;
    }

    @Nullable
    Vector3dc acceleration() {
        return samples.size() < 2 ? null : slope;
    }

    private record Sample(double time, Vector3dc velocity) {}
}
