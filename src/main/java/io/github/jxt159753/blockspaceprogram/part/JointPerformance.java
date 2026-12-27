package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

public record JointPerformance(Kind kind, double maxEffort, double maxSpeed, Optional<Double> min,
                               Optional<Double> max, double defaultTarget, double power) {
    public enum Kind implements StringRepresentable {
        ROTARY("rotary", "max_torque"),
        LINEAR("linear", "max_force");

        private final String name;
        private final String effortField;

        Kind(String name, String effortField) {
            this.name = name;
            this.effortField = effortField;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    private static final Codec<Double> FINITE = Codec.doubleRange(-Double.MAX_VALUE, Double.MAX_VALUE);
    public static final Codec<JointPerformance> CODEC = StringRepresentable.fromEnum(Kind::values)
            .dispatch("kind", JointPerformance::kind, JointPerformance::codec);
    private static final DataMapType<Block, JointPerformance> DATA_MAP = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "joint_performance"),
            Registries.BLOCK, CODEC).synced(CODEC, false).build();
    public static final JointPerformance BEARING = new JointPerformance(Kind.ROTARY, 100_000, 30,
            Optional.empty(), Optional.empty(), 90, 200);
    public static final JointPerformance HINGE = new JointPerformance(Kind.ROTARY, 100_000, 30,
            Optional.of(-90.0), Optional.of(90.0), 90, 200);

    public static final JointPerformance STRUT = new JointPerformance(Kind.LINEAR, 50_000, 0.5,
            Optional.of(0.0), Optional.of(3.0), 3, 200);
    public static final JointPerformance CARRIAGE = new JointPerformance(Kind.LINEAR, 50_000, 1,
            Optional.of(0.0), Optional.of(0.0), 0, 200);

    public JointPerformance withTravel(double lower, double upper, double target) {
        return new JointPerformance(kind, maxEffort, maxSpeed, Optional.of(lower), Optional.of(upper),
                Math.clamp(target, lower, upper), power);
    }

    private static MapCodec<JointPerformance> codec(Kind kind) {
        return RecordCodecBuilder.<JointPerformance>mapCodec(instance -> instance.group(
                Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE).fieldOf(kind.effortField)
                        .forGetter(JointPerformance::maxEffort),
                Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE).fieldOf("max_speed").forGetter(JointPerformance::maxSpeed),
                FINITE.optionalFieldOf("min").forGetter(JointPerformance::min),
                FINITE.optionalFieldOf("max").forGetter(JointPerformance::max),
                FINITE.fieldOf("default_target").forGetter(JointPerformance::defaultTarget),
                Codec.doubleRange(0, Double.MAX_VALUE).fieldOf("power").forGetter(JointPerformance::power)
        ).apply(instance, (effort, speed, min, max, target, power) ->
                new JointPerformance(kind, effort, speed, min, max, target, power)))
                .flatXmap(JointPerformance::validate, JointPerformance::validate);
    }

    private static DataResult<JointPerformance> validate(JointPerformance value) {
        boolean both = value.min.isPresent() && value.max.isPresent() && value.min.get() <= value.max.get();
        boolean unlimited = value.kind == Kind.ROTARY && value.min.isEmpty() && value.max.isEmpty();
        return (both || unlimited) && value.defaultTarget == value.clampTarget(value.defaultTarget)
                ? DataResult.success(value) : DataResult.error(() -> "Invalid joint range or default target");
    }

    public double clampTarget(double target) {
        return Math.clamp(target, min.orElse(Double.NEGATIVE_INFINITY), max.orElse(Double.POSITIVE_INFINITY));
    }

    public JointPerformance reverse() {
        return new JointPerformance(kind, maxEffort, maxSpeed, max.map(value -> -value), min.map(value -> -value),
                -defaultTarget, power);
    }

    public static JointPerformance lookup(BlockState state) {
        var value = state.getBlockHolder().getData(DATA_MAP);
        var fallback = switch (state.getBlock()) {
            case JointBlock.Strut ignored -> STRUT;
            case JointBlock.Carriage ignored -> CARRIAGE;
            case JointBlock.Hinge ignored -> HINGE;
            default -> BEARING;
        };
        if (value == null || value.kind() != fallback.kind()) {
            return fallback;
        }
        // A strut is fully retracted at assembly. Carriage limits depend on the rails in the finished node.
        return state.getBlock() instanceof JointBlock.Strut
                ? value.withTravel(0, Math.max(0, value.max().orElseThrow()), value.defaultTarget()) : value;
    }

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(DATA_MAP);
    }
}
