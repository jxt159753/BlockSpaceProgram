package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

/** The inboard lower edge and its signed hinge axis, in hull coordinates at assembly time. */
public record PartGridFin(Vec3 hinge, Direction facing, Direction axis, Performance performance) {
    public record Performance(double area, double dragCoefficient, double controlCoefficient, double deploySeconds) {
        private static final Performance DEFAULT = new Performance(1, 1.5, 0.6, 1.5);
        private static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
        private static final Codec<Double> NON_NEGATIVE = Codec.doubleRange(0, Double.MAX_VALUE);
        static final Codec<Performance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                POSITIVE.optionalFieldOf("area", DEFAULT.area()).forGetter(Performance::area),
                NON_NEGATIVE.optionalFieldOf("drag_coefficient", DEFAULT.dragCoefficient()).forGetter(Performance::dragCoefficient),
                NON_NEGATIVE.optionalFieldOf("control_coefficient", DEFAULT.controlCoefficient()).forGetter(Performance::controlCoefficient),
                POSITIVE.optionalFieldOf("deploy_seconds", DEFAULT.deploySeconds()).forGetter(Performance::deploySeconds)
        ).apply(instance, Performance::new));
    }

    static final Codec<PartGridFin> CODEC = RecordCodecBuilder.<PartGridFin>create(instance -> instance.group(
            Vec3.CODEC.fieldOf("hinge").forGetter(PartGridFin::hinge),
            Direction.CODEC.fieldOf("facing").forGetter(PartGridFin::facing),
            Direction.CODEC.fieldOf("axis").forGetter(PartGridFin::axis),
            Performance.CODEC.fieldOf("performance").forGetter(PartGridFin::performance)
    ).apply(instance, PartGridFin::new)).validate(fin -> fin.facing().getAxis() == fin.axis().getAxis()
            ? DataResult.error(() -> "A grid fin's hinge must be perpendicular to its outward normal")
            : DataResult.success(fin));

    private static final DataMapType<Block, Performance> PROFILES = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "grid_fin_performance"),
            Registries.BLOCK, Performance.CODEC).synced(Performance.CODEC, false).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(PROFILES);
    }

    static @Nullable Performance lookup(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return null;
        var profile = state.getBlockHolder().getData(PROFILES);
        return profile == null && state.getBlock() instanceof GridFinBlock ? Performance.DEFAULT : profile;
    }

    static List<PartGridFin> bake(List<HullBlock> blocks) {
        var fins = new ArrayList<PartGridFin>();
        for (var block : blocks) {
            var performance = lookup(block.state());
            if (performance != null) {
                var facing = block.state().getValue(BlockStateProperties.HORIZONTAL_FACING);
                var hinge = Vec3.atCenterOf(block.pos()).relative(facing, -0.5).relative(Direction.DOWN, 0.5);
                // Rotating the up vector around this axis by +90 degrees gives the outward normal.
                fins.add(new PartGridFin(hinge, facing, facing.getCounterClockWise(), performance));
            }
        }
        return fins;
    }
}
