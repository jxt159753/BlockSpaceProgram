package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public final class JointControl {
    private JointControl() {}

    public static String kind(ShipJoint joint) {
        if (joint.bearing()) return "bearing";
        return joint.performance().kind() == JointPerformance.Kind.ROTARY ? "hinge" : "linear";
    }

    public static List<Integer> activeNodes(ShipDesign design, ShipJoints.Connection connection) {
        return design.components(java.util.Set.of(connection.link())).stream()
                .filter(nodes -> nodes.contains(connection.active())).findFirst().orElse(List.of());
    }

    public static JointFrames.Frame[] nodeFrames(ShipDesign design, List<ShipJoints.Reading> readings) {
        var indices = ShipJoints.segmentIndices(design);
        var identity = new JointFrames.Frame(new org.joml.Vector3d(), new org.joml.Quaterniond());
        var frames = JointFrames.resolve(identity, ShipJoints.connections(design), indices,
                index -> index < readings.size() ? readings.get(index).position() : 0);
        var perNode = new JointFrames.Frame[indices.length];
        for (int i = 0; i < indices.length; i++) perNode[i] = frames[indices[i]];
        return perNode;
    }

    static ShipDesign settings(ShipDesign design, int number, double preset, double speed, int group, double rpm) {
        var connections = ShipJoints.connections(design);
        if (number < 1 || number > connections.size()) return design;
        var connection = connections.get(number - 1);
        var joint = connection.joint();
        if (!joint.accepts(preset, speed, group, rpm)) return design;
        var updated = new ShipJoint(joint.firstIsBase(), joint.axis(), joint.origin(), joint.blocks(),
                joint.performance(), preset, speed, group, rpm);
        if (joint.equals(updated)) return design;
        var links = new ArrayList<>(design.links());
        var link = links.get(connection.link());
        links.set(connection.link(), link.withJoint(updated));
        return new ShipDesign(design.nodes(), links, design.stageCount(), design.sourceNodes());
    }

    static boolean group(ShipFlightControl flight, int group, @Nullable Boolean preset) {
        if (group < 1 || group > 4) return false;
        var entries = flight.jointConnections().stream().filter(c -> c.joint().controlGroup() == group).toList();
        var states = flight.jointReadings();
        boolean extend = preset == null ? toPreset(entries, states) : preset;
        boolean changed = false;
        for (var entry : entries) {
            var joint = entry.joint();
            if (joint.spinRpm() != 0) {
                changed |= flight.commandJoint(entry.number(), "spin", extend ? joint.spinRpm() : 0, 0);
            } else {
                changed |= flight.commandJoint(entry.number(), "target", extend ? joint.target() : 0, 0);
            }
        }
        return changed;
    }

    static boolean toPreset(List<ShipJoints.Connection> entries, List<ShipJoints.Reading> readings) {
        for (var connection : entries) {
            var joint = connection.joint();
            if (connection.number() > readings.size()) return false;
            var state = readings.get(connection.number() - 1);
            if (state.locked()) continue;
            if (joint.spinRpm() != 0) {
                if (state.rpm() != joint.spinRpm()) return true;
            } else {
                double error = state.target() - joint.target();
                if (joint.bearing()) error = Math.IEEEremainder(error, 360);
                if (state.rpm() != 0 || Math.abs(error) > 1e-6) return true;
            }
        }
        return false;
    }
}
