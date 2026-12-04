package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/** Partitions face-connected tank blocks without consulting the world. */
final class StorageTankLayout {
    static final int MAX_WIDTH = 3;
    static final int MAX_HEIGHT = 4_096;
    private static final Comparator<Tank> PREFERENCE = Comparator.comparingInt(Tank::height).reversed()
            .thenComparingInt(tank -> tank.origin().y())
            .thenComparingInt(tank -> tank.origin().x())
            .thenComparingInt(tank -> tank.origin().z());

    private StorageTankLayout() {}

    static <T> List<Tank> partition(Set<Cell> cells, int maxHeight, Map<Cell, T> wetCells, BiPredicate<T, T> sameFluid) {
        var remaining = new HashSet<>(cells);
        var result = new ArrayList<Tank>();
        for (int width = MAX_WIDTH; width >= 1 && !remaining.isEmpty(); width--) {
            var candidates = new PriorityQueue<>(PREFERENCE);
            for (var origin : remaining) {
                int height = heightAt(remaining, origin, width, maxHeight, wetCells, sameFluid);
                if (height > 0) {
                    candidates.add(new Tank(origin, width, height));
                }
            }
            while (!candidates.isEmpty()) {
                var candidate = candidates.remove();
                int height = heightAt(remaining, candidate.origin(), width, candidate.height(), wetCells, sameFluid);
                if (height == candidate.height()) {
                    result.add(candidate);
                    candidate.forEach(remaining::remove);
                } else if (height > 0) {
                    // Removing cells can only shorten a candidate, so its old priority was an upper bound.
                    candidates.add(new Tank(candidate.origin(), width, height));
                }
            }
        }
        return List.copyOf(result);
    }

    private static <T> int heightAt(Set<Cell> remaining, Cell origin, int width, int maxHeight,
            Map<Cell, T> wetCells, BiPredicate<T, T> sameFluid) {
        T fluid = null;
        for (int y = 0; y < maxHeight; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    var cell = origin.offset(x, y, z);
                    if (!remaining.contains(cell)) {
                        return y;
                    }
                    T stored = wetCells.get(cell);
                    if (stored != null) {
                        if (fluid != null && !sameFluid.test(fluid, stored)) {
                            return y;
                        }
                        fluid = stored;
                    }
                }
            }
        }
        return maxHeight;
    }

    record Cell(int x, int y, int z) {
        Cell offset(int dx, int dy, int dz) {
            return new Cell(x + dx, y + dy, z + dz);
        }
    }

    record Tank(Cell origin, int width, int height) {
        int area() {
            return width * width;
        }

        int blocks() {
            return area() * height;
        }

        boolean contains(Cell cell) {
            return cell.x() >= origin.x() && cell.x() < origin.x() + width
                    && cell.y() >= origin.y() && cell.y() < origin.y() + height
                    && cell.z() >= origin.z() && cell.z() < origin.z() + width;
        }

        void forEach(Consumer<Cell> action) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    for (int z = 0; z < width; z++) {
                        action.accept(origin.offset(x, y, z));
                    }
                }
            }
        }

        int amountAt(Cell cell, int amount, int capacityPerBlock) {
            int layer = cell.y() - origin.y();
            int inLayer = Math.clamp(amount - layer * area() * capacityPerBlock, 0, area() * capacityPerBlock);
            int column = (cell.x() - origin.x()) * width + cell.z() - origin.z();
            // Split a partial layer evenly. Assign any indivisible mB in a stable order.
            return inLayer / area() + (column < inLayer % area() ? 1 : 0);
        }
    }
}
