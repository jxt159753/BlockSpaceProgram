package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;

/** Estimates directional RCS torque from six pure torques with zero net force. */
final class AttitudeRcsAuthority {
    private AttitudeRcsAuthority() {}

    static AttitudeRateController.JetTorque solve(List<RcsAllocator.Jet> jets) {
        var positive = new Vector3d();
        var negative = new Vector3d();
        for (int axis = 0; axis < 3; axis++) {
            var direction = new Vector3d().setComponent(axis, 1);
            positive.setComponent(axis, RcsAllocator.pureTorque(jets, direction));
            negative.setComponent(axis, RcsAllocator.pureTorque(jets, direction.negate()));
        }
        return new AttitudeRateController.JetTorque(positive, negative);
    }
}
