package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class FairingSeparation {
    private FairingSeparation() {}

    static List<Vector3d> radials(Vector3dc axis, List<Body> bodies) {
        var center = new Vector3d();
        double mass = 0;
        for (var body : bodies) {
            center.fma(body.mass(), body.offset());
            mass += body.mass();
        }
        center.div(mass);

        var radials = new ArrayList<Vector3d>(bodies.size());
        for (var body : bodies) {
            var radial = body.offset().sub(center, new Vector3d());
            radial.fma(-radial.dot(axis), axis);
            if (radial.lengthSquared() < 1.0e-12) {
                radial.zero();
            } else {
                radial.normalize();
            }
            radials.add(radial);
        }
        return radials;
    }

    static Vector3d spin(Vector3dc axis, Vector3dc radial, double speed, double height) {
        return axis.cross(radial, new Vector3d()).mul(speed / (2 * Math.max(0.5, height)));
    }

    record Body(Vector3dc offset, double mass) {}
}
