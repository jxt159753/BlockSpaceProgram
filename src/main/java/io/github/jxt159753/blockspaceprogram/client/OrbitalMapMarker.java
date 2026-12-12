package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import java.util.function.DoubleFunction;

/** Predicts a sampled marker and blends small changes when its trajectory is replaced. */
final class OrbitalMapMarker {
    private static final double MAX_EXTRAPOLATION_SECONDS = 2;
    private static final double CORRECTION_SECONDS = 0.25;
    private static final double SNAP_DISTANCE = 1_000;

    private Sample sample;
    private OrbitVector correction = OrbitVector.ZERO;
    private double correctedAt;

    OrbitalMapMarker(Sample sample) {
        this.sample = sample;
    }

    OrbitVector retarget(Sample next, double now, double frameSeconds) {
        var displayed = position(now, frameSeconds);
        var predicted = next.position(now);
        var offset = displayed.subtract(predicted);
        boolean snap = offset.lengthSquared() > SNAP_DISTANCE * SNAP_DISTANCE;
        correction = snap ? OrbitVector.ZERO : offset;
        correctedAt = frameSeconds;
        sample = next;
        return snap ? predicted : displayed;
    }

    OrbitVector position(double now, double frameSeconds) {
        var predicted = sample.position(now);
        double remaining = 1 - (frameSeconds - correctedAt) / CORRECTION_SECONDS;
        return remaining > 0 && correction != OrbitVector.ZERO
                ? predicted.add(correction.scale(remaining)) : predicted;
    }

    record Sample(double seconds, DoubleFunction<OrbitVector> trajectory) {
        OrbitVector position(double now) {
            return trajectory.apply(Math.clamp(now, seconds - MAX_EXTRAPOLATION_SECONDS, seconds + MAX_EXTRAPOLATION_SECONDS));
        }

        static Sample ballistic(double seconds, OrbitVector position, OrbitVector velocity, double mu,
                                DoubleFunction<OrbitVector> center) {
            double radiusSquared = position.lengthSquared();
            var acceleration = radiusSquared > 0 ? position.scale(-mu / (radiusSquared * Math.sqrt(radiusSquared)))
                    : OrbitVector.ZERO;
            return new Sample(seconds, time -> {
                double elapsed = time - seconds;
                return center.apply(time).add(position).add(velocity.scale(elapsed))
                        .add(acceleration.scale(0.5 * elapsed * elapsed));
            });
        }
    }
}
