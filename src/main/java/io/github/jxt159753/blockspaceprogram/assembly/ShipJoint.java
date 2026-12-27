package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.HashSet;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Zero-pose geometry, captured motor performance and player settings for an active connection. */
public record ShipJoint(boolean firstIsBase, Direction axis, Vec3 origin, List<BlockPos> blocks,
                        JointPerformance performance, double target, double speed, int controlGroup, double spinRpm) {
    public ShipJoint(boolean firstIsBase, Direction axis, Vec3 origin, List<BlockPos> blocks,
            JointPerformance performance, double target, double speed, int controlGroup) {
        this(firstIsBase, axis, origin, blocks, performance, target, speed, controlGroup, 0);
    }

    public boolean bearing() {
        return performance.kind() == JointPerformance.Kind.ROTARY && performance.min().isEmpty();
    }

    boolean accepts(double preset, double rate, int group, double rpm) {
        return Double.isFinite(preset) && performance.clampTarget(preset) == preset
                && rate > 0 && rate <= performance.maxSpeed() && group >= 0 && group <= 4
                && (rpm == 0 || bearing() && Math.abs(rpm) * 6 <= performance.maxSpeed());
    }

    static final Codec<ShipJoint> CODEC = RecordCodecBuilder.<ShipJoint>create(instance -> instance.group(
            Codec.BOOL.fieldOf("first_is_base").forGetter(ShipJoint::firstIsBase),
            Direction.CODEC.fieldOf("axis").forGetter(ShipJoint::axis),
            Vec3.CODEC.fieldOf("origin").forGetter(ShipJoint::origin),
            BlockPos.CODEC.listOf().fieldOf("blocks").forGetter(ShipJoint::blocks),
            JointPerformance.CODEC.fieldOf("performance").forGetter(ShipJoint::performance),
            Codec.doubleRange(-Double.MAX_VALUE, Double.MAX_VALUE).fieldOf("target").forGetter(ShipJoint::target),
            Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE).fieldOf("speed").forGetter(ShipJoint::speed),
            Codec.intRange(0, 4).optionalFieldOf("control_group", 0).forGetter(ShipJoint::controlGroup),
            Codec.doubleRange(-Double.MAX_VALUE, Double.MAX_VALUE).optionalFieldOf("spin_rpm", 0.0).forGetter(ShipJoint::spinRpm)
    ).apply(instance, ShipJoint::new)).validate(joint ->
            !joint.blocks.isEmpty() && new HashSet<>(joint.blocks).size() == joint.blocks.size()
                    && Double.isFinite(joint.origin.x) && Double.isFinite(joint.origin.y) && Double.isFinite(joint.origin.z)
                    && joint.accepts(joint.target, joint.speed, joint.controlGroup, joint.spinRpm)
                    ? DataResult.success(joint) : DataResult.error(() -> "Invalid ship joint geometry or settings"));

    public ShipJoint {
        blocks = List.copyOf(blocks);
    }

    ShipJoint in(PartPose frame) {
        return frame.equals(PartPose.ROOT) ? this : transform(frame.rotation()::rotate, frame::point);
    }

    ShipJoint relativeTo(PartPose frame) {
        return frame.equals(PartPose.ROOT) ? this : transform(frame::localDirection, frame::localPoint);
    }

    private ShipJoint transform(UnaryOperator<Direction> rotate, UnaryOperator<Vec3> point) {
        return new ShipJoint(firstIsBase, rotate.apply(axis), point.apply(origin),
                blocks.stream().map(block -> BlockPos.containing(point.apply(Vec3.atCenterOf(block)))).toList(),
                performance, target, speed, controlGroup, spinRpm);
    }

    ShipJoint withBlocks(List<BlockPos> retained) {
        return new ShipJoint(firstIsBase, axis, origin, retained, performance, target, speed, controlGroup, spinRpm);
    }

    ShipJoint withSettingsFrom(ShipJoint old, boolean sameBaseSide, boolean sameGeometry, boolean carriage) {
        if (old.performance.kind() != performance.kind()) {
            return this;
        }
        boolean reversed = axis.getAxis() == old.axis.getAxis() && sameBaseSide == (axis == old.axis.getOpposite());
        var profile = sameGeometry ? (reversed ? old.performance.reverse() : old.performance) : performance;
        double preset = reversed ? -old.target : old.target;
        // The rails can change while the marker, axis and pivot stay in exactly the same place.
        if (carriage) {
            profile = profile.withTravel(performance.min().orElseThrow(), performance.max().orElseThrow(),
                    performance.defaultTarget());
            if (old.target == old.performance.defaultTarget()) {
                preset = performance.defaultTarget();
            }
        }
        return new ShipJoint(firstIsBase, axis, origin, blocks, profile,
                profile.clampTarget(preset), Math.min(old.speed, profile.maxSpeed()), old.controlGroup,
                profile.min().isEmpty() ? Math.clamp(reversed ? -old.spinRpm : old.spinRpm,
                        -profile.maxSpeed() / 6, profile.maxSpeed() / 6) : 0);
    }
}
