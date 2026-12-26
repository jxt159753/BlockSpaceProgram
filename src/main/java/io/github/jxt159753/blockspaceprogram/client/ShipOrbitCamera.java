package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** The camera's orientation in either the ship's frame or the world's frame. */
final class ShipOrbitCamera {
    private static final double MOUSE_RADIANS = Math.toRadians(0.15);

    private final boolean locked;
    private final Quaterniond orientation;
    private double yawDirection = 1;

    ShipOrbitCamera(boolean locked, Quaterniondc worldView, Quaterniondc shipOrientation) {
        this.locked = locked;
        orientation = new Quaterniond(worldView);
        if (locked) {
            orientation.premul(new Quaterniond(shipOrientation).conjugate());
        }
        orientation.normalize();
        updateYawDirection();
    }

    boolean locked() {
        return locked;
    }

    void turn(double yaw, double pitch) {
        // MouseHandler has already applied sensitivity, smoothing and the invert option.
        if (pitch != 0) {
            orientation.rotateX(-pitch * MOUSE_RADIANS);
            updateYawDirection();
        }
        // Pre-multiply so yaw uses the ship's or world's Y axis, even after pitching.
        orientation.rotateLocalY(-yaw * MOUSE_RADIANS * yawDirection).normalize();
    }

    private void updateYawDirection() {
        // Screen up dotted with reference up changes sign when the view turns upside down.
        // At a pole, keep the last direction so roundoff cannot reverse consecutive inputs.
        double upY = orientation.transformPositiveY(new Vector3d()).y;
        if (Math.abs(upY) > 1e-7) {
            yawDirection = Math.signum(upY);
        }
    }

    Quaterniond rotation(Quaterniondc shipOrientation) {
        return locked ? new Quaterniond(shipOrientation).mul(orientation) : new Quaterniond(orientation);
    }
}
