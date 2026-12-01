package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class FairingSeparation {
    private FairingSeparation() {}

    static List<Lobe> radials(Vector3dc axis, List<Body> bodies) {
        var center = new Vector3d();
        double mass = 0;
        for (var body : bodies) {
            center.fma(body.mass(), body.offset());
            mass += body.mass();
        }
        center.div(mass);

        var lobes = new ArrayList<Lobe>(bodies.size());
        for (var body : bodies) {
            var radial = body.offset().sub(center, new Vector3d());
            radial.fma(-radial.dot(axis), axis);
            if (radial.lengthSquared() < 1.0e-12) {
                radial.zero();
            } else {
                radial.normalize();
            }
            double height = Math.max(0.5, Math.abs(body.offset().dot(axis)));
            lobes.add(new Lobe(axis, radial, height, body.mass()));
        }
        return lobes;
    }

    static List<Kick> kicks(List<Lobe> lobes, double supportMass, double relativeSpeed) {
        var coupling = new Matrix3d().scaling(supportMass);
        var momentum = new Vector3d();
        for (var lobe : lobes) {
            var radial = lobe.radial();
            double x = radial.x(), y = radial.y(), z = radial.z();
            double mass = lobe.mass();
            coupling.add(new Matrix3d(x * x, x * y, x * z, x * y, y * y, y * z, x * z, y * z, z * z).scale(mass));
            momentum.fma(mass * relativeSpeed, radial);
        }
        // Solve for the shared recoil. Each lobe must gain the target radial speed relative to the same support.
        var recoil = coupling.invert().transform(momentum);
        var kicks = new ArrayList<Kick>(lobes.size());
        for (var lobe : lobes) {
            var radial = lobe.radial();
            double speed = relativeSpeed - radial.dot(recoil);
            var impulse = radial.mul(speed * lobe.mass(), new Vector3d());
            var spin = spin(lobe.axis(), radial, speed, lobe.height());
            kicks.add(new Kick(impulse, spin));
        }
        return kicks;
    }

    static Vector3d spin(Vector3dc axis, Vector3dc radial, double speed, double height) {
        return axis.cross(radial, new Vector3d()).mul(speed / (2 * Math.max(0.5, height)));
    }

    record Body(Vector3dc offset, double mass) {}

    record Lobe(Vector3dc axis, Vector3dc radial, double height, double mass) {}

    record Kick(Vector3dc impulse, Vector3dc spin) {}
}
