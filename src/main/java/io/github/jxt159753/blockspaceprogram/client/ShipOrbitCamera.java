package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;

/** The camera's orientation in either the ship's frame or the world's frame. */
final class ShipOrbitCamera {
    private static final double MOUSE_RADIANS = Math.toRadians(0.15);

    private final boolean locked;
    private final Quaterniond orientation;

    ShipOrbitCamera(boolean locked, Quaterniondc worldView, Quaterniondc shipOrientation) {
        this.locked = locked;
        orientation = new Quaterniond(worldView);
        if (locked) {
            orientation.premul(new Quaterniond(shipOrientation).conjugate());
        }
        orientation.normalize();
    }

    boolean locked() {
        return locked;
    }

    void turn(double yaw, double pitch) {
        // MouseHandler has already applied sensitivity, smoothing and the invert option.
        orientation.rotateY(-yaw * MOUSE_RADIANS).rotateX(-pitch * MOUSE_RADIANS).normalize();
    }

    Quaterniond rotation(Quaterniondc shipOrientation) {
        return locked ? new Quaterniond(shipOrientation).mul(orientation) : new Quaterniond(orientation);
    }
}
