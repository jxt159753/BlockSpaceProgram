package io.github.jxt159753.blockspaceprogram.client;

import java.util.ArrayDeque;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Fits the recent velocity vectors and evaluates the fit at the newest sample. */
final class RendezvousVelocityFit {
    private static final int WINDOW = 5;

    private final ArrayDeque<Sample> samples = new ArrayDeque<>(WINDOW);
    private final Vector3d fitted = new Vector3d();

    void clear() {
        samples.clear();
    }

    void add(double tick, Vector3dc velocity) {
        if (!samples.isEmpty() && tick <= samples.getLast().tick()) {
            samples.clear();
        }
        if (samples.size() == WINDOW) {
            samples.removeFirst();
        }
        samples.addLast(new Sample(tick, new Vector3d(velocity)));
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
            double time = sample.tick() - tick;
            timeSum += time;
            timeSquaredSum += time * time;
            velocitySum.add(sample.velocity());
            timeVelocitySum.fma(time, sample.velocity());
        }
        double denominator = samples.size() * timeSquaredSum - timeSum * timeSum;
        fitted.set(velocitySum).mul(timeSquaredSum).fma(-timeSum, timeVelocitySum).div(denominator);
    }

    @Nullable
    Vector3dc velocity() {
        return samples.isEmpty() ? null : fitted;
    }

    private record Sample(double tick, Vector3dc velocity) {}
}
