package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** A leg's outlet at the center of its mount face, in unscaled block coordinates. */
public record PartLandingLeg(Vec3 foot, Direction direction, Performance performance) {
    public record Performance(double travel, double maxTouchdownSpeed) {
        private static final Performance DEFAULT = new Performance(1.5, 8);
        private static final Codec<Double> POSITIVE = Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE);
        private static final Codec<Performance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                POSITIVE.optionalFieldOf("travel", DEFAULT.travel()).forGetter(Performance::travel),
                POSITIVE.optionalFieldOf("max_touchdown_speed", DEFAULT.maxTouchdownSpeed()).forGetter(Performance::maxTouchdownSpeed)
        ).apply(instance, Performance::new));
    }

    static final Codec<PartLandingLeg> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.fieldOf("foot").forGetter(PartLandingLeg::foot),
            Direction.CODEC.fieldOf("direction").forGetter(PartLandingLeg::direction),
            Performance.CODEC.fieldOf("performance").forGetter(PartLandingLeg::performance)
    ).apply(instance, PartLandingLeg::new));

    static final StreamCodec<FriendlyByteBuf, PartLandingLeg> STREAM_CODEC = StreamCodec.of((buffer, leg) -> {
        buffer.writeVec3(leg.foot());
        buffer.writeEnum(leg.direction());
        buffer.writeDouble(leg.performance().travel());
        buffer.writeDouble(leg.performance().maxTouchdownSpeed());
    }, buffer -> new PartLandingLeg(buffer.readVec3(), buffer.readEnum(Direction.class),
            new Performance(buffer.readDouble(), buffer.readDouble())));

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
            var performance = lookup(block.state());
            if (performance != null) {
                legs.add(new PartLandingLeg(Vec3.atCenterOf(block.pos()),
                        block.state().getOptionalValue(FACING).orElse(Direction.DOWN), performance));
            }
        }
        return legs;
    }
}
