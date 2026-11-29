package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Baked engine rating and outlet in unscaled part coordinates. Exit area is in square blocks. */
public record PartEngine(Outlet outlet, EnginePerformance performance, double electricPower, double exitArea) {
    static final double DEFAULT_EXIT_AREA = 1.0;
    static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
    static final Codec<Double> NON_NEGATIVE = Codec.doubleRange(0, Double.MAX_VALUE);
    private static final Codec<EnginePerformance> PERFORMANCE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            POSITIVE.fieldOf("thrust").forGetter(EnginePerformance::thrust),
            POSITIVE.fieldOf("vacuum_specific_impulse").forGetter(EnginePerformance::vacuumSpecificImpulse),
            NON_NEGATIVE.fieldOf("sea_level_specific_impulse").forGetter(EnginePerformance::seaLevelSpecificImpulse)
    ).apply(instance, EnginePerformance::new));

    public static final Codec<PartEngine> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Outlet.CODEC.fieldOf("outlet").forGetter(PartEngine::outlet),
            PERFORMANCE_CODEC.fieldOf("performance").forGetter(PartEngine::performance),
            NON_NEGATIVE.optionalFieldOf("electric_power", 0.0).forGetter(PartEngine::electricPower),
            POSITIVE.optionalFieldOf("exit_area", DEFAULT_EXIT_AREA).forGetter(PartEngine::exitArea)
    ).apply(instance, PartEngine::new));

    static StreamCodec<FriendlyByteBuf, PartEngine> streamCodec(boolean hasExitArea) {
        return StreamCodec.of((buffer, engine) -> {
            Outlet.STREAM_CODEC.encode(buffer, engine.outlet);
            buffer.writeDouble(engine.performance.thrust());
            buffer.writeDouble(engine.performance.vacuumSpecificImpulse());
            buffer.writeDouble(engine.performance.seaLevelSpecificImpulse());
            buffer.writeDouble(engine.electricPower);
            if (hasExitArea) {
                buffer.writeDouble(engine.exitArea);
            }
        }, buffer -> new PartEngine(Outlet.STREAM_CODEC.decode(buffer),
                new EnginePerformance(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                buffer.readDouble(), hasExitArea ? buffer.readDouble() : DEFAULT_EXIT_AREA));
    }

    public PartEngine(Outlet outlet, EnginePerformance performance, double electricPower) {
        this(outlet, performance, electricPower, DEFAULT_EXIT_AREA);
    }

    public record Outlet(Vec3 point, Direction exhaust) {
        static final Codec<Outlet> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Vec3.CODEC.fieldOf("position").forGetter(Outlet::point),
                Direction.CODEC.fieldOf("face").forGetter(Outlet::exhaust)
        ).apply(instance, Outlet::new));
        static final StreamCodec<FriendlyByteBuf, Outlet> STREAM_CODEC = StreamCodec.of((buffer, outlet) -> {
            buffer.writeVec3(outlet.point);
            buffer.writeEnum(outlet.exhaust);
        }, buffer -> new Outlet(buffer.readVec3(), buffer.readEnum(Direction.class)));

        static Outlet at(BlockPos pos, Direction exhaust) {
            return new Outlet(Vec3.atCenterOf(pos).relative(exhaust, 0.5), exhaust);
        }
    }

    static Direction exhaustDirection(BlockState state) {
        return state.getOptionalValue(BlockStateProperties.FACING)
                .or(() -> state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)).orElse(Direction.DOWN);
    }

    static List<PartEngine> legacy(List<BakedPart.StructureBlock> blocks, EnginePerformance rating, double electricPower,
            @Nullable Vec3 fallbackSize) {
        if (rating.thrust() <= 0 || rating.vacuumSpecificImpulse() <= 0) {
            return List.of();
        }
        var outlets = new ArrayList<Outlet>();
        for (var block : blocks) {
            if (block.state().is(PartType.ENGINE_NOZZLES) && !(block.state().getBlock() instanceof NozzleSegmentBlock)) {
                Direction exhaust = exhaustDirection(block.state());
                outlets.add(Outlet.at(block.pos(), exhaust));
            }
        }
        if (outlets.isEmpty() && fallbackSize != null) {
            outlets.add(new Outlet(new Vec3(fallbackSize.x / 2, 0, fallbackSize.z / 2), Direction.DOWN));
        }
        if (outlets.isEmpty()) {
            return List.of();
        }
        var share = new EnginePerformance(rating.thrust() / outlets.size(),
                rating.vacuumSpecificImpulse(), rating.seaLevelSpecificImpulse());
        double draw = electricPower / outlets.size();
        return outlets.stream().map(outlet -> new PartEngine(outlet, share, draw)).toList();
    }
}
