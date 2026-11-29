package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/** Minecraft's yaw, pitch and roll for a rendered camera relative to its inherited orientation. */
record HandoffCameraAngles(float yaw, float pitch, float roll) {
    static HandoffCameraAngles resolve(Quaternionfc desired, Quaternionfc inherited, boolean mirrored, float previousYaw) {
        var local = new Quaternionf(inherited).invert().mul(desired).normalize();
        var forward = local.transform(new Vector3f(0, 0, -1));
        double horizontal = Math.hypot(forward.x, forward.z);
        float yaw = horizontal < 1.0e-5 ? previousYaw + (mirrored ? 180 : 0)
                : (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-forward.y, horizontal));
        var upright = new Quaternionf().rotationYXZ((float) Math.toRadians(180 - yaw), (float) Math.toRadians(-pitch), 0);
        var twist = upright.conjugate().mul(local);
        float roll = (float) Math.IEEEremainder(Math.toDegrees(-2 * Math.atan2(twist.z, twist.w)), 360);
        return mirrored ? new HandoffCameraAngles(yaw - 180, -pitch, -roll) : new HandoffCameraAngles(yaw, pitch, roll);
    }
}
