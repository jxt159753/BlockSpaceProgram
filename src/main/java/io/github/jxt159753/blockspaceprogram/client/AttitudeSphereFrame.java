package io.github.jxt159753.blockspaceprogram.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Local geographic axes expressed in the pilot's frame. */
record AttitudeSphereFrame(Vector3dc up, Vector3dc north, Vector3dc east) {
    private static final double AXIS_EPSILON = 1e-12;
    private static final double VERTICAL_PITCH = Math.sin(Math.toRadians(89));

    static @Nullable AttitudeSphereFrame from(Vector3dc zenith, Vector3dc northPole, Quaterniondc pilot) {
        if (zenith.lengthSquared() == 0) {
            return null;
        }
        var up = zenith.normalize(new Vector3d());
        var east = northPole.cross(up, new Vector3d());
        if (east.lengthSquared() < AXIS_EPSILON * AXIS_EPSILON) {
            // At a geographic pole any meridian can be the reference. Use local +X.
            east.set(1, 0, 0).cross(up);
        }
        east.normalize();
        var north = up.cross(east, new Vector3d());
        return new AttitudeSphereFrame(pilot.transformInverse(up), pilot.transformInverse(north), pilot.transformInverse(east));
    }

    Angles angles() {
        double sinePitch = Math.clamp(up.y(), -1, 1);
        boolean vertical = Math.abs(sinePitch) >= VERTICAL_PITCH;
        double heading = Math.atan2(vertical ? -east.z() : east.y(), vertical ? -north.z() : north.y());
        double roll = Math.hypot(up.x(), up.z()) <= AXIS_EPSILON ? 0 : Math.atan2(-up.x(), -up.z());
        return new Angles(Math.toDegrees(heading < 0 ? heading + Math.TAU : heading) % 360,
                Math.toDegrees(Math.asin(sinePitch)), Math.toDegrees(roll));
    }

    Vector3d direction(double heading, double pitch) {
        double horizontal = Math.cos(pitch);
        return new Vector3d(north).mul(horizontal * Math.cos(heading))
                .fma(horizontal * Math.sin(heading), east).fma(Math.sin(pitch), up);
    }

    record Angles(double heading, double pitch, double roll) {}
}
