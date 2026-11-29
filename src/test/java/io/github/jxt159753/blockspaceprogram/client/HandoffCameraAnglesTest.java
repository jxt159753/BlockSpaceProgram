package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;

import org.joml.Quaternionf;
import org.junit.Test;

public class HandoffCameraAnglesTest {
    @Test
    public void reconstructsTheFullViewInBothFramesAndPerspectives() {
        var frames = new Quaternionf[] {new Quaternionf(), new Quaternionf().rotationXYZ(1.1f, -0.6f, 2.4f)};
        for (var inherited : frames) {
            for (boolean mirrored : new boolean[] {false, true}) {
                for (float pitch : new float[] {-90, -87, 0, 37, 90}) {
                    var desired = new Quaternionf(inherited).mul(view(166, pitch, -73));
                    var angles = HandoffCameraAngles.resolve(desired, inherited, mirrored, 12);
                    var actual = new Quaternionf(inherited).mul(mirrored
                            ? view(angles.yaw() + 180, -angles.pitch(), -angles.roll())
                            : view(angles.yaw(), angles.pitch(), angles.roll()));
                    assertEquals(1.0f, Math.abs(desired.dot(actual)), 1e-5f);
                }
            }
        }
    }

    private static Quaternionf view(float yaw, float pitch, float roll) {
        return new Quaternionf().rotationYXZ((float) Math.toRadians(180 - yaw),
                (float) Math.toRadians(-pitch), (float) Math.toRadians(-roll));
    }
}
