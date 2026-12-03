package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Measurements in the target port's frame. Its normal points out of the docking face. */
public final class DockingGeometry {
    private static final double LOOKAHEAD_SECONDS = 40;

    private DockingGeometry() {}

    static double angleDegrees(Quaterniondc actual, Quaterniondc aligned) {
        return Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(actual.dot(aligned)))));
    }

    static Reading measure(Vector3dc offset, Vector3dc velocity, Vector3dc normal, Vector3dc tangent,
            double angleDegrees) {
        var bitangent = normal.cross(tangent, new Vector3d());
        double axial = offset.dot(normal);
        double axialSpeed = velocity.dot(normal);
        return new Reading(offset.dot(tangent), offset.dot(bitangent), axial, axial >= 0 ? -axialSpeed : axialSpeed,
                velocity.length(), angleDegrees);
    }

    static double projectedMissSquared(Vector3dc offset, Vector3dc velocity, Vector3dc normal) {
        double axial = offset.dot(normal);
        double axialSpeed = velocity.dot(normal);
        double seconds = axialSpeed == 0 ? 0 : Math.clamp(-axial / axialSpeed, 0, LOOKAHEAD_SECONDS);
        var projected = velocity.mulAdd(seconds, offset, new Vector3d());
        return projected.fma(-projected.dot(normal), normal).lengthSquared();
    }

    public record Reading(double lateralU, double lateralV, double axial, double closing, double speed,
                          double angleDegrees) {}
}
