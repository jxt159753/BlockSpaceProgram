package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3dc;

/** Projects a pilot-space direction onto a disk centered on the pilot's +Y axis. */
record AttitudeProjection(double x, double y, double angle) {
    static AttitudeProjection project(Vector3dc direction, double radius) {
        double sideways = Math.hypot(direction.x(), direction.z());
        double angle = Math.atan2(sideways, direction.y());
        double distance = radius * angle / Math.PI;
        if (sideways <= 1e-12 * Math.abs(direction.y())) {
            // An exactly opposite direction has no azimuth. Put it at the bottom of the rim.
            return new AttitudeProjection(0, distance, angle);
        }
        return new AttitudeProjection(distance * (direction.x() / sideways), distance * (direction.z() / sideways), angle);
    }
}
