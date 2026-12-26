package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import java.util.function.Function;
import org.joml.Intersectiond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Tests the lowest ship cells against the top faces of terrain collision boxes, in world coordinates. */
final class GroundContact {
    static final double REACH = 0.25;
    private static final double EPSILON = 1.0e-6;
    private static final Vector3d EAST = new Vector3d(1, 0, 0);
    private static final Vector3d UP = new Vector3d(0, 1, 0);
    private static final Vector3d SOUTH = new Vector3d(0, 0, 1);

    private GroundContact() {}

    record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        Vector3d center(Vector3d dest) {
            return dest.set((minX + maxX) * 0.5, (minY + maxY) * 0.5, (minZ + maxZ) * 0.5);
        }

        Vector3d halfExtents(Vector3d dest) {
            return dest.set(maxX - minX, maxY - minY, maxZ - minZ).mul(0.5);
        }

        Box union(Box other) {
            return new Box(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }

        boolean intersects(Box other) {
            return minX < other.maxX && maxX > other.minX && minY < other.maxY && maxY > other.minY
                    && minZ < other.maxZ && maxZ > other.minZ;
        }

        boolean contains(Vector3dc point) {
            return point.x() > minX && point.x() < maxX && point.y() > minY && point.y() < maxY
                    && point.z() > minZ && point.z() < maxZ;
        }

        double bottom(Vector3dc up) {
            return up.x() * (up.x() >= 0 ? minX : maxX) + up.y() * (up.y() >= 0 ? minY : maxY)
                    + up.z() * (up.z() >= 0 ? minZ : maxZ);
        }
    }

    static boolean supported(List<Box> cells, Vector3dc origin, Quaterniondc rotation,
            Function<Box, Iterable<Box>> terrain) {
        return supported(cells, origin, rotation, REACH, terrain);
    }

    static boolean supported(List<Box> cells, Vector3dc origin, Quaterniondc rotation, double reach,
            Function<Box, Iterable<Box>> terrain) {
        return supported(cells, origin, rotation, reach, terrain, EPSILON, box -> true);
    }

    static boolean supported(List<Box> cells, Vector3dc origin, Quaterniondc rotation, double reach,
            Function<Box, Iterable<Box>> terrain, double tolerance, java.util.function.Predicate<Box> accept) {
        var up = rotation.transformInverse(UP, new Vector3d());
        double lowest = Double.POSITIVE_INFINITY;
        for (var cell : cells) {
            lowest = Math.min(lowest, cell.bottom(up));
        }
        var xAxis = rotation.transform(EAST, new Vector3d());
        var yAxis = rotation.transform(UP, new Vector3d());
        var zAxis = rotation.transform(SOUTH, new Vector3d());
        var center = new Vector3d();
        var half = new Vector3d();
        for (var cell : cells) {
            double bottom = cell.bottom(up);
            if (bottom > lowest + tolerance) {
                continue;
            }
            cell.halfExtents(half);
            rotation.transform(cell.center(center)).add(origin);
            double dx = Math.abs(xAxis.x) * half.x + Math.abs(yAxis.x) * half.y + Math.abs(zAxis.x) * half.z;
            double dz = Math.abs(xAxis.z) * half.x + Math.abs(yAxis.z) * half.y + Math.abs(zAxis.z) * half.z;
            double footY = bottom + origin.y();
            var feet = new Box(center.x - dx, footY - reach - EPSILON, center.z - dz,
                    center.x + dx, footY + EPSILON, center.z + dz);
            for (var ground : terrain.apply(feet)) {
                if (ground.maxY < feet.minY || ground.minY >= feet.maxY) {
                    continue;
                }
                // The solver can leave a foot slightly inside terrain during a rocking touchdown.
                // Clip the terrain at foot height and test the actual rotated footprint above it.
                double surfaceY = Math.min(ground.maxY, footY);
                var top = new Vector3d((ground.minX + ground.maxX) * 0.5, surfaceY + reach * 0.5,
                        (ground.minZ + ground.maxZ) * 0.5);
                var extent = new Vector3d((ground.maxX - ground.minX) * 0.5 - tolerance, reach * 0.5 + EPSILON,
                        (ground.maxZ - ground.minZ) * 0.5 - tolerance);
                if (Intersectiond.testObOb(center, xAxis, yAxis, zAxis, half, top, EAST, UP, SOUTH, extent)
                        && accept.test(ground)) {
                    return true;
                }
            }
        }
        return false;
    }
}
