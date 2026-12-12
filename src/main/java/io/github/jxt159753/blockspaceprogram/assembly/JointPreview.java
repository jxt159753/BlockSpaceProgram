package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Preview one active subtree at a time in construction coordinates. Never edits the saved pose. */
public final class JointPreview {
    private final BitSet moving = new BitSet();
    private final Set<BlockPos> fixedCells = new HashSet<>();
    private final Set<BlockPos> movingCells = new HashSet<>();
    private final Set<BlockPos> collisions = new HashSet<>();
    private final ShipJoint joint;
    private JointFrames.Frame transform;
    private double shown = Double.NaN;

    public JointPreview(ShipDesign design, ShipJoints.Connection connection) {
        joint = connection.joint();
        JointControl.activeNodes(design, connection).forEach(moving::set);
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            var set = moving.get(i) ? movingCells : fixedCells;
            if (node.hull() != null) {
                var origin = node.hullOrigin();
                node.hull().forEachBlock((pos, state) -> set.add(origin.offset(pos)));
            }
        }
        move(0);
    }

    public boolean moves(int node) {
        return moving.get(node);
    }

    public JointFrames.Frame frame() {
        return transform;
    }

    public Set<BlockPos> collisions() {
        return java.util.Collections.unmodifiableSet(collisions);
    }

    public void move(double position) {
        if (position == shown) return;
        shown = position;
        transform = new JointFrames.Frame(new Vector3d(), new Quaterniond()).child(joint, position);
        collisions.clear();
        if (position == 0) return;
        // Rotation about a cardinal axis reduces the separating-axis test to two rotated squares and a slab.
        double angle = joint.performance().kind() == JointPerformance.Kind.ROTARY ? Math.toRadians(position) : 0;
        double radius = 0.5 * (1 + Math.abs(Math.sin(angle)) + Math.abs(Math.cos(angle))) - 1e-7;
        var axis = joint.axis().getAxis();
        var point = new Vector3d();
        var delta = new Vector3d();
        for (var cell : movingCells) {
            point.set(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
            transform.rotation().transform(point).add(transform.origin());
            var center = BlockPos.containing(point.x, point.y, point.z);
            for (var fixed : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
                if (!fixedCells.contains(fixed)) continue;
                delta.set(fixed.getX() + 0.5, fixed.getY() + 0.5, fixed.getZ() + 0.5).sub(point);
                if (Math.abs(axis.choose(delta.x, delta.y, delta.z)) >= 1 - 1e-7 || !inside(delta, radius)) continue;
                if (inside(transform.rotation().transformInverse(delta), radius)) collisions.add(fixed.immutable());
            }
        }
    }

    private static boolean inside(Vector3d delta, double radius) {
        return Math.abs(delta.x) < radius && Math.abs(delta.y) < radius && Math.abs(delta.z) < radius;
    }
}
