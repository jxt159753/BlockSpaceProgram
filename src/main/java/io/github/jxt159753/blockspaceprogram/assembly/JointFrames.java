package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Transforms from the common construction coordinates to each segment at its joint positions. */
public final class JointFrames {
    private static final Frame IDENTITY = new Frame(new Vector3d(), new Quaterniond());
    private static final JointFrames RIGID = new JointFrames(new Frame[]{IDENTITY}, new int[0]);
    private final Frame[] frames;
    private final int[] segments;

    private JointFrames(Frame[] frames, int[] segments) {
        this.frames = frames;
        this.segments = segments;
    }

    /** The proxy may briefly have an older layout during a simultaneous stage and handoff. */
    public static JointFrames inShip(ShipDesign design, List<Double> positions) {
        if (positions.isEmpty()) return RIGID;
        var links = ShipJoints.connections(design);
        if (positions.size() != links.size()) return RIGID;
        var segments = ShipJoints.segmentIndices(design);
        return new JointFrames(resolve(IDENTITY, links, segments, positions::get), segments);
    }

    public Frame at(int node) {
        return frames[segments.length == 0 ? 0 : segments[node]];
    }


    public record Frame(Vector3dc origin, Quaterniondc rotation) {
        public Vector3d point(Vector3dc point) {
            return rotation.transform(point, new Vector3d()).add(origin);
        }

        Frame child(ShipJoint joint, double value) {
            var axis = axis(joint);
            if (joint.performance().kind() == JointPerformance.Kind.LINEAR) {
                return new Frame(point(axis.mul(value)), rotation);
            }
            var pivot = pivot(joint);
            var child = rotation.rotateAxis(Math.toRadians(value), axis, new Quaterniond());
            return new Frame(point(pivot).sub(child.transform(pivot)), child);
        }
    }

    // Reusing a non-unit root pose in the next transfer squares the previous norm error.
    static Quaterniond transferredOrientation(Quaterniondc delta, Quaterniondc orientation) {
        return delta.mul(orientation, new Quaterniond()).normalize();
    }

    static Vector3d pivot(ShipJoint joint) {
        var pivot = joint.origin();
        return new Vector3d(pivot.x, pivot.y, pivot.z);
    }

    static Vector3d axis(ShipJoint joint) {
        var normal = joint.axis();
        return new Vector3d(normal.getStepX(), normal.getStepY(), normal.getStepZ());
    }

    static Frame[] resolve(Frame root, List<ShipJoints.Connection> joints, int[] segments, IntToDoubleFunction position) {
        var frames = new Frame[joints.size() + 1];
        frames[0] = root;
        int remaining = joints.size();
        while (remaining > 0) {
            int before = remaining;
            for (var connection : joints) {
                int base = segments[connection.base()];
                int child = segments[connection.active()];
                if ((frames[base] == null) == (frames[child] == null)) continue;
                double value = position.applyAsDouble(connection.number() - 1);
                if (frames[base] == null) {
                    frames[base] = frames[child].child(connection.joint(), -value);
                } else {
                    frames[child] = frames[base].child(connection.joint(), value);
                }
                remaining--;
            }
            if (before == remaining) throw new IllegalArgumentException("Disconnected joint graph");
        }
        return frames;
    }
}
