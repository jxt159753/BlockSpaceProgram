package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

public final class TankCavities {
    private TankCavities() {}

    static List<TankCavity> find(List<StructureBlock> blocks, Function<BlockState, TankWallProperties> walls) {
        var wallBlocks = blocks.stream().filter(block -> walls.apply(block.state()) != null).toList();
        if (wallBlocks.isEmpty()) {
            return List.of();
        }
        var states = new HashMap<BlockPos, BlockState>();
        var verticalBounds = new HashMap<Long, VerticalBounds>();
        for (var block : blocks) {
            if (!block.state().isAir()) {
                var pos = block.pos();
                states.put(pos, block.state());
                verticalBounds.computeIfAbsent(columnKey(pos), key -> new VerticalBounds()).include(pos.getY());
            }
        }
        // An air cell with no solid above or below has a straight path to the padded boundary.
        // This avoids walking the exterior of a sparse hull's potentially huge bounding box.
        Predicate<BlockPos> outside = pos -> {
            var bounds = verticalBounds.get(columnKey(pos));
            return bounds == null || pos.getY() <= bounds.min || pos.getY() >= bounds.max;
        };
        var visited = new HashSet<BlockPos>();
        var cavities = new ArrayList<TankCavity>();
        var air = Blocks.AIR.defaultBlockState();
        for (var wall : wallBlocks) {
            for (var side : Direction.values()) {
                var seed = wall.pos().relative(side);
                if (states.containsKey(seed) || visited.contains(seed) || outside.test(seed)) {
                    continue;
                }
                var cells = new HashSet<BlockPos>();
                var inspection = flood(seed, pos -> states.getOrDefault(pos, air), walls,
                        outside.or(visited::contains), Integer.MAX_VALUE, cells);
                visited.addAll(cells);
                if (inspection.cavity() != null) {
                    cavities.add(inspection.cavity());
                }
            }
        }
        return List.copyOf(cavities);
    }

    /** Checks the air behind a clicked wall against the actual world, including any obstructions. */
    public static Inspection inspect(ServerLevel level, BlockPos wall, Direction face, int limit) {
        var seed = wall.relative(face.getOpposite());
        BlockState behind = loadedState(level, seed);
        if (behind == null) {
            return new Inspection(null, seed, null);
        }
        if (!behind.isAir()) {
            return new Inspection(null, null, null);
        }
        var bounds = wallBounds(level, wall, limit);
        return flood(seed, pos -> loadedState(level, pos), TankWallProperties::lookup,
                pos -> bounds != null && (pos.getX() <= bounds.minX() || pos.getX() >= bounds.maxX()
                        || pos.getY() <= bounds.minY() || pos.getY() >= bounds.maxY()
                        || pos.getZ() <= bounds.minZ() || pos.getZ() >= bounds.maxZ()),
                limit, new HashSet<>());
    }

    @Nullable
    private static BoundingBox wallBounds(ServerLevel level, BlockPos wall, int limit) {
        var bounds = new BoundingBox(wall);
        var pending = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        visited.add(wall);
        pending.add(wall);
        while (!pending.isEmpty()) {
            var pos = pending.removeFirst();
            bounds.encapsulate(pos);
            // Faces of the shell can meet at an edge even when the intervening corner block is absent.
            for (var neighbor : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                if (pos.distManhattan(neighbor) == 3 || visited.contains(neighbor)) {
                    continue;
                }
                var state = loadedState(level, neighbor);
                if (state != null && state.is(TankWallProperties.WALLS)) {
                    if (visited.size() == limit) {
                        return null;
                    }
                    var next = neighbor.immutable();
                    visited.add(next);
                    pending.addLast(next);
                }
            }
        }
        return bounds;
    }

    @Nullable
    private static BlockState loadedState(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) ? level.getBlockState(pos) : null;
    }

    private static Inspection flood(BlockPos seed, Function<BlockPos, BlockState> states,
            Function<BlockState, TankWallProperties> walls, Predicate<BlockPos> outside, int limit, Set<BlockPos> cells) {
        if (outside.test(seed)) {
            return new Inspection(null, seed, null);
        }
        var pending = new ArrayDeque<BlockPos>();
        cells.add(seed);
        pending.add(seed);
        ResourceLocation fuel = null;
        double capacity = Double.POSITIVE_INFINITY;
        while (!pending.isEmpty()) {
            var air = pending.removeFirst();
            for (var direction : Direction.values()) {
                var pos = air.relative(direction);
                if (cells.contains(pos)) {
                    continue;
                }
                var state = states.apply(pos);
                if (state == null) {
                    return new Inspection(null, pos, null);
                }
                if (state.isAir()) {
                    if (outside.test(pos) || cells.size() == limit) {
                        return new Inspection(null, pos, null);
                    }
                    cells.add(pos);
                    pending.addLast(pos);
                } else {
                    var wall = walls.apply(state);
                    if (wall == null || fuel != null && !fuel.equals(wall.fuel())) {
                        return new Inspection(null, pos, direction);
                    }
                    fuel = wall.fuel();
                    capacity = Math.min(capacity, wall.capacityPerCell());
                }
            }
        }
        return new Inspection(TankCavity.capture(fuel, capacity, cells), null, null);
    }

    private static long columnKey(BlockPos pos) {
        return ChunkPos.asLong(pos.getX(), pos.getZ());
    }

    public record Inspection(@Nullable TankCavity cavity, @Nullable BlockPos leak, @Nullable Direction towardWall) {}

    private static final class VerticalBounds {
        private int min = Integer.MAX_VALUE;
        private int max = Integer.MIN_VALUE;

        private void include(int y) {
            min = Math.min(min, y);
            max = Math.max(max, y);
        }
    }
}
