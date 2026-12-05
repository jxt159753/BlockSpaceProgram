package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3dc;

/** Orthographic projection along the pilot's +Y axis, with −Z at the top of the screen. */
record AttitudeProjection(double x, double y, double depth) {
    static AttitudeProjection project(Vector3dc direction, double radius) {
        double sideways = Math.hypot(direction.x(), direction.z());
        double length = Math.hypot(sideways, direction.y());
        double depth = direction.y() / length;
        if (depth < 0 && sideways <= 1e-12 * length) {
            // An exactly opposite direction has no azimuth. Point down at the rim.
            return new AttitudeProjection(0, radius, depth);
        }
        double scale = radius / (depth < 0 ? sideways : length);
        return new AttitudeProjection(direction.x() * scale, direction.z() * scale, depth);
    }

    boolean visible() {
        return depth >= -1e-12;
    }
}
