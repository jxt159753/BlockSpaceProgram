package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Rated watts grouped by the three unsigned normals in ship coordinates. */
final class SolarPanelPower {
    private final double[] watts = new double[3];

    void clear() {
        Arrays.fill(watts, 0);
    }

    void add(int axis, double power) {
        watts[axis] += power;
    }

    double total() {
        return watts[0] + watts[1] + watts[2];
    }

    double best() {
        return Math.max(watts[0], Math.max(watts[1], watts[2]));
    }

    double fromSun(double x, double y, double z, Quaterniondc orientation) {
        var local = orientation.transformInverse(new Vector3d(x, y, z));
        return watts[0] * Math.abs(local.x) + watts[1] * Math.abs(local.y) + watts[2] * Math.abs(local.z);
    }
}
