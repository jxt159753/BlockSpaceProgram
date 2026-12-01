package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** The same deployment timeline drives both the support ray and the rendered strut. */
public final class LandingLegDeployment {
    private static final double SWING_END = 0.4;
    private static final double FOLDED_LENGTH = 0.65;

    private LandingLegDeployment() {}

    public static double advance(double progress, boolean deployed, double seconds, double duration) {
        double step = seconds / duration;
        if (deployed) {
            return 1 - progress <= step + 1.0e-12 ? 1 : progress + step;
        }
        return progress <= step + 1.0e-12 ? 0 : progress - step;
    }

    public static Pose at(double progress, Vector3dc down, Vector3dc outward, double scale, double reach,
            double splay, double travel) {
        boolean sideMounted = outward.lengthSquared() != 0;
        double swing = sideMounted ? ease(progress / SWING_END) : 1;
        double angle = Math.toRadians(splay) * swing;
        double vertical = sideMounted ? Math.cos(angle) : 1;
        var axis = down.mul(vertical, new Vector3d());
        double length;
        if (sideMounted) {
            axis.fma(Math.sin(angle), outward);
            double folded = Math.min(FOLDED_LENGTH * scale, reach);
            length = folded + (reach - folded) * ease((progress - SWING_END) / (1 - SWING_END));
        } else {
            length = travel * ease(progress);
        }
        double stroke = progress > 0 ? Math.min(length, travel) : 0;
        return new Pose(axis, length, stroke, vertical, swing);
    }

    private static double ease(double fraction) {
        double t = Math.clamp(fraction, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public record Pose(Vector3dc direction, double length, double stroke, double vertical, double swing) {
        public double verticalStroke() {
            return stroke * vertical;
        }

        public Vector3d foot(Vector3dc anchor) {
            return new Vector3d(anchor).fma(length, direction);
        }
    }
}
