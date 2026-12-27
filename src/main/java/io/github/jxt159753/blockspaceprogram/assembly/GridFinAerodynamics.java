package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Aerodynamic loads in ship axes. The signed control column is independent of the passive drag. */
final class GridFinAerodynamics {
    private GridFinAerodynamics() {}

    // Scale steering alone. Passive drag also feeds the ballistic landing prediction.
    static double controlMultiplier(double mass, double referenceMass, double maximum) {
        return Math.clamp(mass / referenceMass, 1, maximum);
    }

    static Vector3d center(Vector3dc hinge, Vector3dc outward, Vector3dc axis, double progress) {
        double angle = GridFinDeployment.angle(progress);
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        var up = outward.cross(axis, new Vector3d());
        // The hinge runs along the inboard edge, not through the middle of the 0.15 m thick plate.
        return new Vector3d(hinge).fma(0.5 * cos - 0.075 * sin, up).fma(0.5 * sin + 0.075 * cos, outward);
    }

    static Loads loads(Vector3dc outward, Vector3dc arm, Vector3dc linearVelocity, Vector3dc angularVelocity,
            double density, double area, double dragCoefficient, double controlCoefficient, double progress) {
        if (density <= 0 || progress <= 0) return Loads.NONE;
        var velocity = angularVelocity.cross(arm, new Vector3d()).add(linearVelocity);
        double speed = velocity.length();
        if (speed == 0) return Loads.NONE;
        // q / speed lets the cross product account for the sine loss without normalizing a zero vector.
        double scale = 0.5 * density * speed * area * progress;
        var control = outward.cross(velocity, new Vector3d()).mul(scale * controlCoefficient);
        return new Loads(velocity.mul(-scale * dragCoefficient), control);
    }

    record Loads(Vector3dc drag, Vector3dc control) {
        private static final Loads NONE = new Loads(new Vector3d(), new Vector3d());
    }
}
