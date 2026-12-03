package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.CaptureLimits;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class DockingAssistPorts {
    static final CaptureLimits SOFT_LIMITS = CaptureLimits.of(1, 1, 15);
    private static final CaptureLimits APPROACH_LIMITS = CaptureLimits.of(200, Double.POSITIVE_INFINITY, 30);

    private DockingAssistPorts() {}

    record Pose(Port port, Vec3 point, Vec3 velocity, Quaterniondc rotation) {
        Vec3 direction(Direction direction) {
            return vec(rotation.transform(new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ())));
        }

        PartPose alignment(Pose other, CaptureLimits limits) {
            var relative = rotation.conjugate(new Quaterniond()).mul(other.rotation);
            return ShipDocking.capture(port, other.port, relative, other.point.subtract(point),
                    other.velocity.subtract(velocity), limits);
        }
    }

    record Reading(double axial, double lateralU, double lateralV, double closing, double distance, double speed,
                   double angleDegrees) {
        static Reading from(Pose first, Pose second, PartPose alignment) {
            var normal = first.direction(first.port.normal());
            var tangent = first.direction(first.port.tangent());
            var offset = second.point.subtract(first.point);
            var speed = second.velocity.subtract(first.velocity);
            var aligned = new Quaterniond(PartPose.orientation(alignment.rotation()));
            var target = first.rotation.mul(aligned, new Quaterniond()).normalize();
            double error = 2 * Math.acos(Math.min(1, Math.abs(target.dot(second.rotation))));
            return new Reading(offset.dot(normal), offset.dot(tangent), offset.dot(normal.cross(tangent)),
                    -speed.dot(normal), offset.length(), speed.length(), Math.toDegrees(error));
        }
    }

    record Pair(Pose first, Pose second, PartPose alignment) {}

    /** Rank by projected lateral miss at the station's port plane. */
    @Nullable
    static Pair approach(List<Pose> station, List<Pose> visitor) {
        Pair best = null;
        double bestMiss = Double.POSITIVE_INFINITY;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (var first : station) {
            var axis = first.direction(first.port.normal());
            for (var second : visitor) {
                var alignment = first.alignment(second, APPROACH_LIMITS);
                var offset = second.point.subtract(first.point);
                double axial = offset.dot(axis);
                if (alignment == null || axial < 0) {
                    continue;
                }
                var relativeVelocity = second.velocity.subtract(first.velocity);
                double closing = -relativeVelocity.dot(axis);
                double time = closing > 0 ? Math.min(axial / closing, 40) : 0;
                var projected = offset.add(relativeVelocity.scale(time));
                double miss = projected.subtract(axis.scale(projected.dot(axis))).lengthSqr();
                double distance = offset.lengthSqr();
                if (miss < bestMiss || miss == bestMiss && distance < bestDistance) {
                    best = new Pair(first, second, alignment);
                    bestMiss = miss;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    static Vec3 vec(Vector3dc value) {
        return new Vec3(value.x(), value.y(), value.z());
    }

    static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }
}
