package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

/** A side hinge or bottom outlet in unscaled block coordinates. */
public record PartLandingLeg(Vec3 anchor, Direction down, Direction facing, Performance performance) {
    public record Performance(double travel, double maxTouchdownSpeed, double reach, double splay, double deployTime) {
        private static final Performance DEFAULT = new Performance(1.5, 8, 3, 25, 1.5);
        private static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
        private static final Codec<Performance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                POSITIVE.optionalFieldOf("travel", DEFAULT.travel()).forGetter(Performance::travel),
                POSITIVE.optionalFieldOf("max_touchdown_speed", DEFAULT.maxTouchdownSpeed()).forGetter(Performance::maxTouchdownSpeed),
                POSITIVE.optionalFieldOf("reach", DEFAULT.reach()).forGetter(Performance::reach),
                Codec.doubleRange(0, Math.nextDown(90.0)).optionalFieldOf("splay", DEFAULT.splay()).forGetter(Performance::splay),
                POSITIVE.optionalFieldOf("deploy_time", DEFAULT.deployTime()).forGetter(Performance::deployTime)
        ).apply(instance, Performance::new));
    }

    static final Codec<PartLandingLeg> CODEC = RecordCodecBuilder.<PartLandingLeg>create(instance -> instance.group(
            Vec3.CODEC.fieldOf("foot").forGetter(PartLandingLeg::anchor),
            Direction.CODEC.fieldOf("direction").forGetter(PartLandingLeg::facing),
            Direction.CODEC.optionalFieldOf("down").forGetter(leg -> Optional.of(leg.down())),
            Performance.CODEC.fieldOf("performance").forGetter(PartLandingLeg::performance)
    ).apply(instance, (anchor, facing, down, performance) -> down
            .map(axis -> new PartLandingLeg(anchor, axis, facing, performance))
            .orElseGet(() -> fromBlockCenter(anchor, facing, performance))))
            .validate(leg -> leg.facing() == leg.down().getOpposite()
                    ? DataResult.error(() -> "A landing leg must face down or perpendicular to its down axis")
                    : DataResult.success(leg));

    static final StreamCodec<FriendlyByteBuf, PartLandingLeg> STREAM_CODEC = StreamCodec.of((buffer, leg) -> {
        buffer.writeVec3(leg.anchor());
        buffer.writeEnum(leg.facing());
        buffer.writeEnum(leg.down());
        var performance = leg.performance();
        buffer.writeDouble(performance.travel());
        buffer.writeDouble(performance.maxTouchdownSpeed());
        buffer.writeDouble(performance.reach());
        buffer.writeDouble(performance.splay());
        buffer.writeDouble(performance.deployTime());
    }, buffer -> {
        Vec3 anchor = buffer.readVec3();
        Direction facing = buffer.readEnum(Direction.class);
        Direction down = buffer.readEnum(Direction.class);
        return new PartLandingLeg(anchor, down, facing, new Performance(buffer.readDouble(), buffer.readDouble(),
                buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
    });

    static PartLandingLeg readLegacy(FriendlyByteBuf buffer) {
        return fromBlockCenter(buffer.readVec3(), buffer.readEnum(Direction.class),
                new Performance(buffer.readDouble(), buffer.readDouble(), Performance.DEFAULT.reach(),
                        Performance.DEFAULT.splay(), Performance.DEFAULT.deployTime()));
    }

    private static final DataMapType<Block, Performance> PROFILES = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "landing_leg_performance"),
            Registries.BLOCK, Performance.CODEC).synced(Performance.CODEC, false).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(PROFILES);
    }

    @Nullable
    static Performance lookup(BlockState state) {
        if (!state.is(PartType.LANDING_LEGS)) {
            return null;
        }
        var performance = state.getBlockHolder().getData(PROFILES);
        return performance == null ? Performance.DEFAULT : performance;
    }

    static List<PartLandingLeg> bake(List<BakedPart.StructureBlock> blocks) {
        var legs = new ArrayList<PartLandingLeg>();
        for (var block : blocks) {
            var state = block.state();
            var performance = lookup(state);
            if (performance != null) {
                Direction facing = state.getOptionalValue(LandingLegBlock.FACING)
                        .or(() -> state.getOptionalValue(BlockStateProperties.FACING))
                        .or(() -> state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)).orElse(Direction.DOWN);
                legs.add(fromBlockCenter(Vec3.atCenterOf(block.pos()), facing, performance));
            }
        }
        return legs;
    }

    private static PartLandingLeg fromBlockCenter(Vec3 center, Direction facing, Performance performance) {
        if (facing.getAxis().isHorizontal()) {
            Vec3 hinge = center.relative(facing, 0.5).relative(Direction.UP, 0.5);
            return new PartLandingLeg(hinge, Direction.DOWN, facing, performance);
        }
        return new PartLandingLeg(center, Direction.DOWN, Direction.DOWN, performance);
    }
}
