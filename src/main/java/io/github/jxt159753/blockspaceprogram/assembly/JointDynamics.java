package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Composite inertia and force routing in the coordinate system of the root plot. */
final class JointDynamics {
    record Body(JointFrames.Frame frame, double mass, Vector3dc center, Matrix3dc inertia) {}

    /** Integrate point impulses in root coordinates, then return them about each segment's own COM. */
    static final class Load {
        private final Vector3d impulse = new Vector3d();
        private final Vector3d moment = new Vector3d();

        void clear() {
            impulse.zero();
            moment.zero();
        }

        void add(Vector3dc force, Vector3dc armCrossForce, double seconds) {
            impulse.fma(seconds, force);
            moment.fma(seconds, armCrossForce);
        }

        void torque(Vector3dc torque, double seconds) {
            moment.fma(seconds, torque);
        }

        Vector3d linear(Body body) {
            return body.frame().rotation().transformInverse(impulse, new Vector3d());
        }

        Vector3d angular(Body body) {
            var lever = body.frame().point(body.center());
            return body.frame().rotation().transformInverse(moment.sub(lever.cross(impulse), new Vector3d()));
        }
    }

    private final List<Body> bodies;
    private final int[] segments;
    private final Load[] loads;
    private final double mass;
    private final Vector3d center = new Vector3d();
    private final Matrix3d inertia = new Matrix3d().zero();
    private final Matrix3d inverse;

    JointDynamics(List<Body> bodies, int[] segments) {
        this.bodies = List.copyOf(bodies);
        this.segments = segments;
        loads = new Load[bodies.size()];
        mass = bodies.stream().mapToDouble(Body::mass).sum();
        for (var body : bodies) center.fma(body.mass() / mass, body.frame().point(body.center()));
        for (int i = 0; i < bodies.size(); i++) {
            loads[i] = new Load();
            var body = bodies.get(i);
            var rotation = new Matrix3d().rotation(body.frame().rotation());
            var offset = body.frame().point(body.center()).sub(center);
            double x = offset.x, y = offset.y, z = offset.z, m = body.mass();
            inertia.add(new Matrix3d(rotation).mul(body.inertia()).mul(rotation.transpose()));
            inertia.add(new Matrix3d(
                    m * (y * y + z * z), -m * x * y, -m * x * z,
                    -m * x * y, m * (x * x + z * z), -m * y * z,
                    -m * x * z, -m * y * z, m * (x * x + y * y)));
        }
        inverse = inertia.invert(new Matrix3d());
    }

    JointFrames.Frame frame(int node) {
        return bodies.get(segments[node]).frame();
    }

    Load load(int node) {
        return loads[segments[node]];
    }

    Body body(int node) {
        return bodies.get(segments[node]);
    }

    void clear() {
        for (var load : loads) load.clear();
    }

    double mass() {
        return mass;
    }

    Vector3dc center() {
        return center;
    }

    Matrix3dc inertia() {
        return inertia;
    }

    Matrix3dc inverse() {
        return inverse;
    }
}
