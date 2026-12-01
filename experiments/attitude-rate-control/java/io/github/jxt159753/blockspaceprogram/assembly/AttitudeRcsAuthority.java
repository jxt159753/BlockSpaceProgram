package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Pure torques remain valid as the centre of mass moves because their net force is zero. */
final class AttitudeRcsAuthority {
    long tick = Long.MIN_VALUE;
    long nanos;
    boolean rebuilt;
    private List<ShipRcs.Thruster> previous = List.of();
    private AttitudeRateController.JetTorque torque = AttitudeRateController.JetTorque.NONE;

    AttitudeRateController.JetTorque update(long tick, long start, List<ShipRcs.Thruster> active, Vector3dc center) {
        this.tick = tick;
        rebuilt = !active.equals(previous);
        if (rebuilt) {
            previous = active;
            var jets = active.stream().map(mount -> mount.jet(center)).toList();
            var positive = new Vector3d();
            var negative = new Vector3d();
            for (int axis = 0; axis < 3; axis++) {
                var direction = new Vector3d().setComponent(axis, 1);
                positive.setComponent(axis, RcsAllocator.pureTorque(jets, direction));
                negative.setComponent(axis, RcsAllocator.pureTorque(jets, direction.negate()));
            }
            torque = new AttitudeRateController.JetTorque(positive, negative);
        }
        nanos = System.nanoTime() - start;
        return torque;
    }

    AttitudeRateController.JetTorque torque() {
        return torque;
    }
}
