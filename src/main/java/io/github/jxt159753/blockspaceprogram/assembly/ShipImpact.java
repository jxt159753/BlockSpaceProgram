package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.GroundContact.Box;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Intersectiond;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Contact geometry and normal speeds in a collision box's coordinate frame. */
final class ShipImpact {
    static final double REACH = 0.25;
    private static final double EPSILON = 1.0e-6;
    private static final Vector3d[] AXES = {new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), new Vector3d(0, 0, 1)};

    private ShipImpact() {}

    static double closingSpeed(Vector3dc linear, Vector3dc angular, Vector3dc center, Vector3dc point, Vector3dc normal) {
        var arm = point.sub(center, new Vector3d());
        return -angular.cross(arm, arm).add(linear).dot(normal);
    }

    static double excess(double closingSpeed, double resistance) {
        return Math.max(0, closingSpeed - resistance);
    }

    static double penetrationDepth(double excess, double seconds) {
        return excess * seconds;
    }

    /** A segment from the contact point into the ship, in ship coordinates. */
    static final class Penetration {
        private final Vector3dc point;
        private final Vector3dc inward;
        private final double depth;
        private final Vector2d interval = new Vector2d();

        Penetration(Vector3dc point, Vector3dc inwardNormal, double depth) {
            this.point = point;
            inward = inwardNormal;
            this.depth = depth;
        }

        boolean reaches(Box box) {
            interval.set(0, depth);
            return depth > 0
                    && clip(point.x(), inward.x(), box.minX(), box.maxX())
                    && clip(point.y(), inward.y(), box.minY(), box.maxY())
                    && clip(point.z(), inward.z(), box.minZ(), box.maxZ())
                    && interval.y > 0;
        }

        private boolean clip(double start, double direction, double min, double max) {
            if (Math.abs(direction) < EPSILON) {
                return start >= min && start <= max;
            }
            double first = (min - start) / direction;
            double last = (max - start) / direction;
            interval.x = Math.max(interval.x, Math.min(first, last));
            interval.y = Math.min(interval.y, Math.max(first, last));
            return interval.x <= interval.y + EPSILON;
        }
    }

    record Contact(Vector3dc point, Vector3dc normal) {}

    /** Reuses the ship's rotated axes and scratch geometry while visiting its collision boxes. */
    static final class Probe {
        private final Vector3d[] axes;
        private final Quaterniondc rotation;
        private final Vector3dc origin;
        private final Vector3d center = new Vector3d();
        private final Vector3d half = new Vector3d();
        private final Vector3d extent = new Vector3d();
        private final Vector3d obstacleCenter = new Vector3d();
        private final Vector3d obstacleHalf = new Vector3d();
        private final Vector3d faceCenter = new Vector3d();
        private final Vector3d faceHalf = new Vector3d();
        private final Vector3d point = new Vector3d();
        private final Vector3d outside = new Vector3d();

        Probe(Vector3dc origin, Quaterniondc rotation) {
            this.origin = origin;
            this.rotation = rotation;
            axes = new Vector3d[] {rotation.transform(AXES[0], new Vector3d()),
                    rotation.transform(AXES[1], new Vector3d()), rotation.transform(AXES[2], new Vector3d())};
        }

        Box select(Box cell) {
            rotation.transform(cell.center(center)).add(origin);
            cell.halfExtents(half);
            for (int axis = 0; axis < 3; axis++) {
                extent.setComponent(axis, Math.abs(axes[0].get(axis)) * half.x + Math.abs(axes[1].get(axis)) * half.y
                        + Math.abs(axes[2].get(axis)) * half.z);
            }
            double reach = REACH + EPSILON;
            return new Box(center.x - extent.x - reach, center.y - extent.y - reach, center.z - extent.z - reach,
                    center.x + extent.x + reach, center.y + extent.y + reach, center.z + extent.z + reach);
        }

        @Nullable Contact nearestFace(Box obstacle, List<Box> neighbors) {
            obstacle.center(obstacleCenter);
            obstacle.halfExtents(obstacleHalf);
            double nearest = Double.POSITIVE_INFINITY;
            Contact contact = null;
            for (int axis = 0; axis < 3; axis++) {
                double sign = Math.copySign(1, center.get(axis) - obstacleCenter.get(axis));
                double plane = obstacleCenter.get(axis) + sign * obstacleHalf.get(axis);
                double gap = sign * (center.get(axis) - plane) - extent.get(axis);
                double distance = Math.abs(gap);
                if (gap > REACH + EPSILON || distance >= nearest) {
                    continue;
                }
                // Test the finite face against the rotated cell. Shrinking the sides excludes coplanar edges.
                faceHalf.set(Math.max(0, obstacleHalf.x - EPSILON), Math.max(0, obstacleHalf.y - EPSILON),
                        Math.max(0, obstacleHalf.z - EPSILON)).setComponent(axis, (REACH + EPSILON) * 0.5);
                faceCenter.set(obstacleCenter).setComponent(axis, plane + sign * (REACH - EPSILON) * 0.5);
                if (!Intersectiond.testObOb(center, axes[0], axes[1], axes[2], half, faceCenter,
                        AXES[0], AXES[1], AXES[2], faceHalf)) {
                    continue;
                }
                point.set(center);
                for (int side = 0; side < 3; side++) {
                    double projection = sign * axes[side].get(axis);
                    if (Math.abs(projection) > EPSILON) {
                        point.fma(-Math.copySign(half.get(side), projection), axes[side]);
                    }
                }
                for (int side = 0; side < 3; side++) {
                    double limit = faceHalf.get(side);
                    double middle = faceCenter.get(side);
                    point.setComponent(side, side == axis ? plane : Math.clamp(point.get(side), middle - limit, middle + limit));
                }
                outside.set(point).fma(sign * EPSILON, AXES[axis]);
                if (neighbors.stream().anyMatch(box -> box != obstacle && box.contains(outside))) {
                    continue;
                }
                nearest = distance;
                contact = new Contact(new Vector3d(point), AXES[axis].mul(sign, new Vector3d()));
            }
            return contact;
        }
    }
}
