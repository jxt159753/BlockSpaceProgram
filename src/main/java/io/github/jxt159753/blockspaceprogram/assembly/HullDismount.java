package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

final class HullDismount {
    private static final int MAX_AIR_BLOCKS = 512;
    private static final int EXIT_RANGE = 8;

    private HullDismount() {}

    static BoundingBox blockBounds(AABB bounds) {
        return new BoundingBox(Mth.floor(bounds.minX), Mth.floor(bounds.minY), Mth.floor(bounds.minZ),
                Mth.ceil(bounds.maxX) - 1, Mth.ceil(bounds.maxY) - 1, Mth.ceil(bounds.maxZ) - 1);
    }

    static boolean isCabinAir(BoundingBox bounds, BlockPos cell, Predicate<BlockPos> occupied) {
        if (!bounds.isInside(cell) || occupied.test(cell)) {
            return false;
        }
        // The bounded exterior search alone can run out of cells above a large open deck.
        for (BlockPos above = cell.above(); above.getY() <= bounds.maxY(); above = above.above()) {
            if (occupied.test(above)) {
                return !reachesExterior(bounds, cell, occupied);
            }
        }
        return false;
    }

    static boolean reachesExterior(BoundingBox bounds, BlockPos start, Predicate<BlockPos> occupied) {
        if (occupied.test(start)) {
            return false;
        }
        if (!bounds.isInside(start)) {
            return true;
        }
        var visited = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        visited.add(start);
        pending.add(start);
        while (!pending.isEmpty()) {
            BlockPos cell = pending.removeFirst();
            for (Direction direction : Direction.values()) {
                BlockPos next = cell.relative(direction);
                if (!bounds.isInside(next)) {
                    return true;
                }
                if (visited.size() < MAX_AIR_BLOCKS && !occupied.test(next) && visited.add(next)) {
                    pending.addLast(next);
                }
            }
        }
        return false;
    }

    @Nullable static BlockPos findCabinSpot(BoundingBox bounds, BlockPos seat, Predicate<BlockPos> occupied,
            Predicate<BlockPos> clear) {
        // Stay next to the seat. Connected air alone can lead through a vent into another compartment.
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var feet = seat.relative(side);
            if (occupied.test(feet.below()) && fitsInside(bounds, feet, occupied, clear)) {
                return feet;
            }
        }
        return fitsInside(bounds, seat.above(), occupied, clear) ? seat.above() : null;
    }

    private static boolean fitsInside(BoundingBox bounds, BlockPos feet, Predicate<BlockPos> occupied,
            Predicate<BlockPos> clear) {
        var head = feet.above();
        return bounds.isInside(feet) && bounds.isInside(head)
                && !occupied.test(feet) && !occupied.test(head) && clear.test(feet);
    }

    @Nullable static BlockPos findExit(BoundingBox bounds, BlockPos seat, Predicate<BlockPos> clear) {
        int minY = bounds.minY() - EXIT_RANGE;
        int maxY = bounds.maxY() + EXIT_RANGE;
        int seatY = seat.getY();
        for (int offset = 0; seatY + offset <= maxY || seatY - offset >= minY; offset++) {
            if (seatY + offset <= maxY) {
                var above = nearestAtHeight(bounds, seat, seatY + offset, clear);
                if (above != null) {
                    return above;
                }
            }
            if (offset > 0 && seatY - offset >= minY) {
                var below = nearestAtHeight(bounds, seat, seatY - offset, clear);
                if (below != null) {
                    return below;
                }
            }
        }
        return null;
    }

    @Nullable private static BlockPos nearestAtHeight(BoundingBox bounds, BlockPos seat, int y,
            Predicate<BlockPos> clear) {
        BlockPos closest = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        boolean side = y >= bounds.minY() && y <= bounds.maxY();
        for (int x = bounds.minX() - EXIT_RANGE; x <= bounds.maxX() + EXIT_RANGE; x++) {
            boolean skipInterior = side && x >= bounds.minX() && x <= bounds.maxX();
            for (int z = bounds.minZ() - EXIT_RANGE; z <= bounds.maxZ() + EXIT_RANGE; z++) {
                if (skipInterior && z == bounds.minZ()) {
                    z = bounds.maxZ() + 1;
                }
                double distance = Mth.square((double) x - seat.getX()) + Mth.square((double) z - seat.getZ());
                if (distance < closestDistance) {
                    var candidate = new BlockPos(x, y, z);
                    if (clear.test(candidate)) {
                        closest = candidate;
                        closestDistance = distance;
                    }
                }
            }
        }
        return closest;
    }
}
