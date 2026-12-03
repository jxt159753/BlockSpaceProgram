package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

/** A two-sided wing rooted at the middle of a block face, in unscaled part coordinates. */
public record PartSolarPanel(Vec3 root, Direction facing, Direction.Axis axis, Performance performance) {
    public record Performance(double power, double length, double deployTime, double maxDynamicPressure) {
        private static final Performance DEFAULT = new Performance(300, 3, 3, 2_000);
        private static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
        private static final Codec<Double> NON_NEGATIVE = Codec.doubleRange(0, Double.MAX_VALUE);
        static final Codec<Performance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                NON_NEGATIVE.optionalFieldOf("power", DEFAULT.power()).forGetter(Performance::power),
                POSITIVE.optionalFieldOf("length", DEFAULT.length()).forGetter(Performance::length),
                POSITIVE.optionalFieldOf("deploy_time", DEFAULT.deployTime()).forGetter(Performance::deployTime),
                NON_NEGATIVE.optionalFieldOf("max_dynamic_pressure", DEFAULT.maxDynamicPressure())
                        .forGetter(Performance::maxDynamicPressure)
        ).apply(instance, Performance::new));
    }

    static final Codec<PartSolarPanel> CODEC = RecordCodecBuilder.<PartSolarPanel>create(instance -> instance.group(
            Vec3.CODEC.fieldOf("root").forGetter(PartSolarPanel::root),
            Direction.CODEC.fieldOf("facing").forGetter(PartSolarPanel::facing),
            Direction.Axis.CODEC.fieldOf("axis").forGetter(PartSolarPanel::axis),
            Performance.CODEC.fieldOf("performance").forGetter(PartSolarPanel::performance)
    ).apply(instance, PartSolarPanel::new)).validate(panel -> panel.facing().getAxis() == panel.axis()
            ? DataResult.error(() -> "A solar panel's normal must be perpendicular to its facing")
            : DataResult.success(panel));

    static final StreamCodec<FriendlyByteBuf, PartSolarPanel> STREAM_CODEC = StreamCodec.of((buffer, panel) -> {
        buffer.writeVec3(panel.root());
        buffer.writeEnum(panel.facing());
        buffer.writeEnum(panel.axis());
        var performance = panel.performance();
        buffer.writeDouble(performance.power());
        buffer.writeDouble(performance.length());
        buffer.writeDouble(performance.deployTime());
        buffer.writeDouble(performance.maxDynamicPressure());
    }, buffer -> new PartSolarPanel(buffer.readVec3(), buffer.readEnum(Direction.class), buffer.readEnum(Direction.Axis.class),
            new Performance(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble())));

    private static final DataMapType<Block, Performance> PROFILES = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "solar_panel_performance"),
            Registries.BLOCK, Performance.CODEC).synced(Performance.CODEC, false).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(PROFILES);
    }

    public static @Nullable Performance lookup(BlockState state) {
        var profile = state.getBlockHolder().getData(PROFILES);
        if (profile != null && state.hasProperty(BlockStateProperties.FACING) && state.hasProperty(BlockStateProperties.AXIS)) {
            return profile;
        }
        return state.getBlock() instanceof SolarPanelBlock ? Performance.DEFAULT : null;
    }

    public static Direction positive(Direction.Axis axis) {
        return Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
    }

    static List<PartSolarPanel> bake(List<BakedPart.StructureBlock> blocks) {
        var panels = new ArrayList<PartSolarPanel>();
        for (var block : blocks) {
            var state = block.state();
            var performance = lookup(state);
            if (performance != null) {
                var facing = state.getValue(BlockStateProperties.FACING);
                var axis = SolarPanelBlock.perpendicular(facing, state.getValue(BlockStateProperties.AXIS));
                panels.add(new PartSolarPanel(Vec3.atCenterOf(block.pos()).relative(facing, 0.5), facing, axis, performance));
            }
        }
        return panels;
    }
}
