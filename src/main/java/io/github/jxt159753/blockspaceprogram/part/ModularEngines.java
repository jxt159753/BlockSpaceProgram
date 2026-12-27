package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.joml.Vector3d;

public final class ModularEngines {
    private static final double ROUND_NOZZLE_DIAMETER_INSET = 0.12;
    private static final DataMapType<Block, Chamber> PROFILES = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "engine_performance"),
            Registries.BLOCK, Chamber.CODEC).synced(Chamber.CODEC, false).build();

    private ModularEngines() {}

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(PROFILES);
    }

    public static boolean isChamber(BlockState state) {
        return isChamber(state, ModularEngines::profile);
    }

    public static boolean isAlignedChamber(BlockState state, Direction facing) {
        return PartEngine.exhaustDirection(state) == facing && isChamber(state);
    }

    private static boolean isChamber(BlockState state, Function<BlockState, Chamber> profiles) {
        return state.getBlock() instanceof CombustionChamberBlock || profiles.apply(state) != null;
    }

    static Chamber profile(BlockState state) {
        return state.getBlockHolder().getData(PROFILES);
    }

    static List<PartEngine> bake(List<HullBlock> blocks) {
        return bake(blocks, state -> state.getBlock() instanceof NozzleSegmentBlock
                ? state.getValue(BlockStateProperties.FACING) : null, ModularEngines::profile);
    }

    static List<PartEngine> bake(List<HullBlock> blocks, Function<BlockState, Direction> nozzleFacing,
            Function<BlockState, Chamber> profiles) {
        var segments = new HashMap<BlockPos, Direction>();
        var chambers = new HashMap<BlockPos, BlockState>();
        for (var block : blocks) {
            BlockState state = block.state();
            Direction facing = nozzleFacing.apply(state);
            if (facing != null) {
                segments.put(block.pos(), facing);
            } else if (isChamber(state, profiles)) {
                chambers.put(block.pos(), state);
            }
        }

        var engines = new ArrayList<PartEngine>();
        var visited = new HashSet<BlockPos>();
        for (var block : blocks) {
            Direction facing = segments.get(block.pos());
            if (facing == null || !visited.add(block.pos())) {
                continue;
            }
            var pending = new ArrayDeque<BlockPos>();
            var outlets = new ArrayList<Vector3d>();
            var sides = NozzleSegmentBlock.sides(facing);
            Direction.Axis columnAxis = sides.get(1).getAxis();
            Direction.Axis rowAxis = sides.get(0).getAxis();
            int minColumn = block.pos().get(columnAxis);
            int maxColumn = minColumn;
            int minRow = block.pos().get(rowAxis);
            int maxRow = minRow;
            var attached = new HashMap<BlockPos, BlockState>();
            pending.add(block.pos());
            while (!pending.isEmpty()) {
                BlockPos segment = pending.removeFirst();
                int column = segment.get(columnAxis);
                int row = segment.get(rowAxis);
                minColumn = Math.min(minColumn, column);
                maxColumn = Math.max(maxColumn, column);
                minRow = Math.min(minRow, row);
                maxRow = Math.max(maxRow, row);
                Vec3 point = Vec3.atCenterOf(segment).relative(facing, 0.5);
                outlets.add(new Vector3d(point.x, point.y, point.z));
                BlockState adjacent = chambers.get(segment.relative(facing.getOpposite()));
                if (adjacent != null && PartEngine.exhaustDirection(adjacent) == facing) {
                    attached.put(segment, adjacent);
                }
                for (Direction side : sides) {
                    BlockPos neighbor = segment.relative(side);
                    if (segments.get(neighbor) == facing && visited.add(neighbor)) {
                        pending.addLast(neighbor);
                    }
                }
            }
            if (attached.isEmpty()) {
                continue;
            }
            int count = outlets.size();
            int square = NozzleSquare.sideLength(maxColumn - minColumn + 1, maxRow - minRow + 1, count);
            double exitArea = count;
            if (square > 0) {
                var layout = new Block[square * square];
                for (var entry : attached.entrySet()) {
                    int column = entry.getKey().get(columnAxis) - minColumn;
                    int row = entry.getKey().get(rowAxis) - minRow;
                    layout[row * square + column] = entry.getValue().getBlock();
                }
                if (ChamberSquare.sideLength(square, cell -> layout[cell]) == ChamberSquare.INVALID) {
                    throw new InvalidChamberSquare(square);
                }
                double radius = (square - ROUND_NOZZLE_DIAMETER_INSET) / 2;
                exitArea = Math.PI * radius * radius;
            } else if (attached.size() > 1) {
                throw new SharedNozzle();
            }

            Chamber profile = profiles.apply(attached.values().iterator().next());
            if (profile != null) {
                var center = EnginePerformance.outletCenter(outlets);
                var outlet = new PartEngine.Outlet(new Vec3(center.x, center.y, center.z), facing);
                double gimbal = attached.values().stream().map(profiles)
                        .mapToDouble(chamber -> chamber == null ? 0 : chamber.gimbalDegrees()).min().orElse(0);
                engines.add(new PartEngine(outlet, profile.rating(count, attached.size(), gimbal),
                        profile.electricPower() * attached.size(), exitArea));
            }
        }
        return engines;
    }

    public static final class SharedNozzle extends RuntimeException {}

    public static final class InvalidChamberSquare extends RuntimeException {
        private final int nozzleSide;

        private InvalidChamberSquare(int nozzleSide) {
            this.nozzleSide = nozzleSide;
        }

        public Component message() {
            return Component.translatable("assembly.blockspaceprogram.hull_chamber_square_" + nozzleSide);
        }
    }

    record Tier(int segments, double vacuum, double seaLevel) {
        private static final Codec<Tier> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("segments").forGetter(Tier::segments),
                PartEngine.POSITIVE.fieldOf("vacuum_specific_impulse").forGetter(Tier::vacuum),
                PartEngine.POSITIVE.fieldOf("sea_level_specific_impulse").forGetter(Tier::seaLevel)
        ).apply(instance, Tier::new));
    }

    record Chamber(double thrust, double electricPower, List<Tier> tiers, double gimbalDegrees) {
        Chamber(double thrust, double electricPower, List<Tier> tiers) {
            this(thrust, electricPower, tiers, 0);
        }

        private static final Codec<List<Tier>> TIERS = Tier.CODEC.listOf().validate(tiers -> {
            if (tiers.isEmpty() || tiers.getFirst().segments() != 1) {
                return DataResult.error(() -> "The first nozzle tier must start at one segment");
            }
            for (int i = 1; i < tiers.size(); i++) {
                if (tiers.get(i).segments() <= tiers.get(i - 1).segments()) {
                    return DataResult.error(() -> "Nozzle tiers must be ordered by increasing segment count");
                }
            }
            return DataResult.success(tiers);
        });

        private static final Codec<Chamber> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartEngine.POSITIVE.fieldOf("thrust").forGetter(Chamber::thrust),
                PartEngine.NON_NEGATIVE.optionalFieldOf("electric_power", 0.0).forGetter(Chamber::electricPower),
                TIERS.fieldOf("tiers").forGetter(Chamber::tiers),
                PartEngine.GIMBAL_DEGREES.optionalFieldOf("gimbal_degrees", 0.0).forGetter(Chamber::gimbalDegrees)
        ).apply(instance, Chamber::new));

        EnginePerformance rating(int segments, int chamberCount, double gimbal) {
            Tier selected = tiers.getFirst();
            for (Tier tier : tiers) {
                if (tier.segments() > segments) {
                    break;
                }
                selected = tier;
            }
            return new EnginePerformance(thrust * chamberCount, selected.vacuum(), selected.seaLevel(), gimbal);
        }
    }
}
