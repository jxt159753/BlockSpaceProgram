package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class HandoffMotion {
    private static final double MAX_EXTRAPOLATION = 0.25;

    private HandoffMotion() {}

    static Pose transform(Pose old, Quaterniondc rotation, Vector3dc sourceAnchor, Vector3dc targetAnchor) {
        var anchor = rotation.transform(new Vector3d(old.anchor()).sub(sourceAnchor)).add(targetAnchor);
        return new Pose(anchor, new Quaterniond(rotation).mul(old.orientation()));
    }

    static Pose extrapolate(Pose start, Vector3dc center, Vector3dc velocity, Vector3dc acceleration,
            Vector3dc angularVelocity, double seconds) {
        double speed = angularVelocity.length();
        var spin = new Quaterniond();
        if (speed > 0) {
            spin.rotationAxis(speed * seconds, angularVelocity.x() / speed, angularVelocity.y() / speed,
                    angularVelocity.z() / speed);
        }
        var anchor = spin.transform(new Vector3d(start.anchor()).sub(center)).add(center)
                .fma(seconds, velocity).fma(0.5 * seconds * seconds, acceleration);
        return new Pose(anchor, spin.mul(start.orientation()));
    }

    static double advance(double presented, double frameSeconds, double serverSeconds, double sinceSample) {
        double limit = serverSeconds + Math.clamp(sinceSample, 0, MAX_EXTRAPOLATION);
        return Math.max(presented, Math.min(presented + frameSeconds, limit));
    }

    static double angle(Quaterniondc from, Quaterniondc to) {
        var delta = new Quaterniond(from).conjugate().mul(to).normalize();
        return 2 * Math.atan2(Math.hypot(Math.hypot(delta.x, delta.y), delta.z), Math.abs(delta.w));
    }

    record Pose(Vector3dc anchor, Quaterniondc orientation) {
        Pose blend(Pose other, double weight) {
            return new Pose(anchor.lerp(other.anchor, weight, new Vector3d()),
                    orientation.slerp(other.orientation, weight, new Quaterniond()));
        }

        Vector3d toWorld(Vector3dc point) {
            return orientation.transform(point, new Vector3d()).add(anchor);
        }
    }
}
