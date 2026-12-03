package io.github.jxt159753.blockspaceprogram.assembly;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** The directions perpendicular to prograde in the flight reference frame. */
public record FlightAttitudeDirections(Vector3dc normal, Vector3dc radialOut) {
    public static final Vector3dc SURFACE_UP = new Vector3d(0, 1, 0);
    private static final double MIN_TANGENTIAL_SPEED = 0.1;

    /** Position is relative to the central body and velocity is in m/s, both on the same axes. */
    @Nullable
    public static FlightAttitudeDirections from(Vector3dc position, Vector3dc velocity) {
        // The cross product with unit r has the magnitude of the tangential velocity.
        var normal = position.normalize(new Vector3d()).cross(velocity);
        double tangentialSpeedSquared = normal.lengthSquared();
        if (!Double.isFinite(tangentialSpeedSquared)
                || tangentialSpeedSquared < MIN_TANGENTIAL_SPEED * MIN_TANGENTIAL_SPEED) {
            return null;
        }
        normal.normalize();
        var radialOut = velocity.normalize(new Vector3d()).cross(normal).normalize();
        return new FlightAttitudeDirections(normal, radialOut);
    }

    public Vector3d antiNormal() {
        return normal.negate(new Vector3d());
    }

    public Vector3d radialIn() {
        return radialOut.negate(new Vector3d());
    }
}
