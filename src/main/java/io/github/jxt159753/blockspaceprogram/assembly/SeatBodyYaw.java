package io.github.jxt159753.blockspaceprogram.assembly;

public final class SeatBodyYaw {
    private static final float HEAD_LIMIT = 85;

    private SeatBodyYaw() {}

    public static float resolve(float seatYaw, float headYaw) {
        float offset = (headYaw - seatYaw) % 360;
        if (offset >= 180) {
            offset -= 360;
        } else if (offset < -180) {
            offset += 360;
        }
        // Use the head yaw's revolution so the renderer can subtract the two angles directly.
        return headYaw - Math.clamp(offset, -HEAD_LIMIT, HEAD_LIMIT);
    }
}
