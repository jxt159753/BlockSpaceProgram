package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartGridFin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Assembly-time fin geometry in ship axes, with one target and per-fin animation clocks. */
public final class ShipGridFins {
    private final List<Mount> mounts;
    private final double[] phases;
    private final GridFinDeployment deployment;

    public ShipGridFins(ShipDesign design, boolean deployed) {
        var captured = new ArrayList<Mount>();
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            var rotation = node.pose().rotation();
            for (var fin : node.gridFins()) {
                var point = node.point(fin.hinge());
                captured.add(new Mount(index, new Vector3d(point.x, point.y, point.z),
                        new Vector3d(rotation.rotate(fin.facing()).step()), new Vector3d(rotation.rotate(fin.axis()).step()),
                        fin.performance()));
            }
        }
        mounts = List.copyOf(captured);
        deployment = new GridFinDeployment(deployed && !mounts.isEmpty());
        phases = new double[mounts.size()];
        if (deployed) Arrays.fill(phases, 1);
    }

    public record Mount(int node, Vector3dc hinge, Vector3dc outward, Vector3dc axis, PartGridFin.Performance performance) {
        Vector3d center(double progress) {
            return GridFinAerodynamics.center(hinge, outward, axis, progress);
        }
    }

    public List<Mount> mounts() {
        return mounts;
    }

    public double progress(int index) {
        return GridFinDeployment.progress(phases[index]);
    }

    public void advance(boolean deployed, double seconds) {
        for (int i = 0; i < mounts.size(); i++) {
            phases[i] = GridFinDeployment.advance(phases[i], deployed, seconds, mounts.get(i).performance().deploySeconds());
        }
    }

    boolean deployed() {
        return deployment.deployed();
    }

    void inheritEdited(ShipGridFins source) {
        if (mounts.isEmpty()) return;
        deployment.copyFrom(source.deployment);
        int[] previous = ShipFlightState.previousMounts(source.mounts, mounts);
        for (int i = 0; i < previous.length; i++) {
            if (previous[i] >= 0) phases[i] = source.phases[previous[i]];
        }
    }

    void inherit(ShipGridFins source, int offset) {
        if (source.mounts.isEmpty()) return;
        if (offset == 0) deployment.copyFrom(source.deployment);
        System.arraycopy(source.phases, 0, phases, offset, source.phases.length);
    }

    /** New hull nodes retain the stored order of their fins when a ship splits. */
    void inheritFragment(ShipGridFins source, int[] nodes) {
        if (mounts.isEmpty()) return;
        deployment.copyFrom(source.deployment);
        int[] next = new int[nodes.length];
        for (int i = mounts.size() - 1; i >= 0; i--) next[mounts.get(i).node()] = i;
        for (int i = 0; i < source.mounts.size(); i++) {
            int node = nodes[source.mounts.get(i).node()];
            if (node >= 0) phases[next[node]++] = source.phases[i];
        }
    }

    Forces step(boolean atmosphere, boolean landed, double seconds, double density, Quaterniondc orientation,
            Vector3dc linearVelocity, Vector3dc angularVelocity, Vector3dc center, BitSet damage) {
        return step(atmosphere, landed, seconds, density, orientation, linearVelocity, angularVelocity, center, damage, null, 1);
    }

    Forces step(boolean atmosphere, boolean landed, double seconds, double density, Quaterniondc orientation,
            Vector3dc linearVelocity, Vector3dc angularVelocity, Vector3dc center, BitSet damage,
            @Nullable JointDynamics dynamics, double controlMultiplier) {
        if (mounts.isEmpty()) return Forces.NONE;
        deployment.step(atmosphere, linearVelocity.y(), landed, seconds);
        advance(deployed(), seconds);
        if (!atmosphere || density <= 0) return Forces.NONE;
        var velocity = orientation.transformInverse(linearVelocity, new Vector3d());
        var spin = orientation.transformInverse(angularVelocity, new Vector3d());
        var drag = new Vector3d();
        var moment = new Vector3d();
        var actuators = new ArrayList<RcsAllocator.Actuator>();
        for (int i = 0; i < mounts.size(); i++) {
            var fin = mounts.get(i);
            if (damage.get(fin.node()) || phases[i] == 0) continue;
            double progress = progress(i);
            var point = fin.center(progress);
            var outward = fin.outward();
            if (dynamics != null) {
                var frame = dynamics.frame(fin.node());
                point = frame.point(point);
                outward = frame.rotation().transform(outward, new Vector3d());
            }
            var arm = point.sub(center, new Vector3d());
            var profile = fin.performance();
            var loads = GridFinAerodynamics.loads(outward, arm, velocity, spin, density, profile.area(),
                    profile.dragCoefficient(), profile.controlCoefficient() * controlMultiplier, progress);
            // Articulated ships route passive drag to its segment as well as steering forces.
            if (dynamics != null) {
                dynamics.load(fin.node()).add(loads.drag(), point.cross(loads.drag(), new Vector3d()), seconds);
            }
            drag.add(loads.drag());
            moment.add(arm.cross(loads.drag()));
            if (loads.control().lengthSquared() > 0) {
                actuators.add(RcsAllocator.Actuator.single(fin.node(), point, loads.control()));
            }
        }
        return new Forces(drag, moment, actuators);
    }

    record Forces(Vector3dc drag, Vector3dc moment, List<RcsAllocator.Actuator> actuators) {
        private static final Forces NONE = new Forces(new Vector3d(), new Vector3d(), List.of());
    }
}
