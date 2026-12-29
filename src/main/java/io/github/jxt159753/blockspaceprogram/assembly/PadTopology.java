package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Only geometry survives a tick. Always query the live fluid capability on each exposed side. */
final class PadTopology {
    static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
    private static final Direction[] FACES = Direction.values();
    private record Face(BlockPos neighbor, Direction side) {}

    final Set<BlockPos> cells;
    final BlockPos first;
    private final WorldWrapping.XAxis wrapping;
    private final List<Face> boundary;

    private PadTopology(Set<BlockPos> cells, WorldWrapping.XAxis wrapping, boolean cache) {
        this.cells = cells;
        this.first = cells.stream().min(ORDER).orElseThrow();
        this.wrapping = wrapping;
        if (cache) {
            boundary = new ArrayList<>();
            scan((neighbor, side) -> {
                boundary.add(new Face(neighbor, side));
                return false;
            });
        } else {
            boundary = null;
        }
    }

    // A missing member can split a component. Any new connection must cross its old boundary.
    // Test both against loaded blocks, including neighbors that were unloaded when we scanned.
    private boolean matches(WorldWrapping.XAxis axis, Predicate<BlockPos> isPad) {
        if (!wrapping.equals(axis)) return false;
        for (var cell : cells) if (!isPad.test(cell)) return false;
        for (var face : boundary) if (isPad.test(face.neighbor)) return false;
        return true;
    }

    void visitBoundary(BiPredicate<BlockPos, Direction> stop) {
        if (boundary == null) {
            scan(stop);
            return;
        }
        for (var face : boundary) {
            if (stop.test(face.neighbor, face.side)) return;
        }
    }

    private void scan(BiPredicate<BlockPos, Direction> stop) {
        for (var cell : cells) {
            for (var face : FACES) {
                var neighbor = wrapping.fold(cell.relative(face));
                if (!cells.contains(neighbor) && stop.test(neighbor, face.getOpposite())) return;
            }
        }
    }

    static final class Cache {
        // Limit retained geometry per level. Larger networks still visit every face on demand.
        static final int CELL_LIMIT = 8192;
        private Map<BlockPos, PadTopology> previous = new HashMap<>();
        private Map<BlockPos, PadTopology> current = new HashMap<>();
        private int remaining = CELL_LIMIT;

        void nextTick() {
            for (var unused : previous.values()) remaining += unused.cells.size();
            var old = previous;
            previous = current;
            current = old;
            current.clear();
        }

        PadTopology resolve(BlockPos start, WorldWrapping.XAxis wrapping, Predicate<BlockPos> isPad,
                Supplier<Set<BlockPos>> connectedPads) {
            // Keep the same flood-fill seed so that even the order of competing sources is preserved.
            var result = previous.remove(start);
            if (result != null) {
                if (result.matches(wrapping, isPad)) {
                    current.put(start, result);
                    return result;
                }
                remaining += result.cells.size();
            }
            var cells = connectedPads.get();
            result = new PadTopology(cells, wrapping, cells.size() <= remaining);
            if (result.boundary != null) {
                remaining -= cells.size();
                current.put(start, result);
            }
            return result;
        }
    }
}
