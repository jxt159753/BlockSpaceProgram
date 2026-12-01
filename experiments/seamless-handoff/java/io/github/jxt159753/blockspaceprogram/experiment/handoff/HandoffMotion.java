package io.github.jxt159753.blockspaceprogram.experiment.handoff;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public final class HandoffMotion {
    private HandoffMotion() {}

    public static Quaterniond angularStep(Vector3dc angularVelocity, double seconds) {
        double speed = angularVelocity.length();
        return speed == 0 ? new Quaterniond()
                : new Quaterniond().rotationAxis(speed * seconds, angularVelocity.x() / speed,
                        angularVelocity.y() / speed, angularVelocity.z() / speed);
    }

    public static double angleDegrees(Quaterniondc left, Quaterniondc right) {
        var delta = new Quaterniond(left).conjugate().mul(right).normalize();
        return Math.toDegrees(2 * Math.atan2(Math.hypot(Math.hypot(delta.x, delta.y), delta.z), Math.abs(delta.w)));
    }
}
