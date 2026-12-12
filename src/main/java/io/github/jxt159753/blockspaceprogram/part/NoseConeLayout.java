package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Fits each marker to its horizontal structural component, omitting cut faces. */
public final class NoseConeLayout {
    private static final int[][] NEIGHBORS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private NoseConeLayout() {}

    public static Map<Cell, Fit> fit(Set<Cell> markers, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected) {
        var fits = new LinkedHashMap<Cell, Fit>();
        match(markers, markers::contains, structural, connected).forEach((marker, match) -> fits.put(marker, match.fit()));
        return fits;
    }

    public static Map<Cell, Match> match(Set<Cell> targets, Predicate<Cell> hasMarker, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected) {
        var matches = new LinkedHashMap<Cell, Match>();
        var layers = new HashMap<Cell, Layer>();
        for (var marker : targets) {
            var support = new Cell(marker.x(), marker.y() - 1, marker.z());
            if (!structural.test(support)) {
                matches.put(marker, new Match(fallback(marker, Issue.NO_SUPPORT), Set.of(support), Set.of()));
                continue;
            }
            var layer = layers.get(support);
            if (layer == null) {
                layer = findLayer(support, hasMarker, structural, connected, layers);
            }
            matches.put(marker, new Match(layer.fit(marker), layer.dependencies, layer.cells));
        }
        return matches;
    }

    private static Layer findLayer(Cell support, Predicate<Cell> hasMarker, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected, Map<Cell, Layer> layers) {
        var layer = new Layer(support);
        var pending = new ArrayDeque<Cell>();
        layers.put(support, layer);
        pending.add(support);
        while (!pending.isEmpty()) {
            var cell = pending.remove();
            var above = new Cell(cell.x(), cell.y() + 1, cell.z());
            layer.dependencies.add(cell);
            layer.dependencies.add(above);
            layer.include(cell, hasMarker.test(above));
            for (int[] offset : NEIGHBORS) {
                var next = new Cell(cell.x() + offset[0], cell.y(), cell.z() + offset[1]);
                layer.dependencies.add(next);
                if (!layers.containsKey(next) && structural.test(next) && connected.test(cell, next)) {
                    layers.put(next, layer);
                    pending.add(next);
                }
            }
        }
        layer.dependencies = Set.copyOf(layer.dependencies);
        layer.cells = Set.copyOf(layer.cells);
        return layer;
    }

    public static Fit fallback(Cell marker, Issue issue) {
        return new Fit(marker.x() + 0.5, marker.y(), marker.z() + 0.5, 1, issue);
    }

    public static boolean centered(int x, int z, double axisX, double axisZ) {
        return Math.abs(x + 0.5 - axisX) <= 0.5 && Math.abs(z + 0.5 - axisZ) <= 0.5;
    }

    public record Cell(int x, int y, int z) {}

    public record Fit(double x, int y, double z, double diameter, Issue issue) {}

    public record Match(Fit fit, Set<Cell> dependencies, Set<Cell> layer) {}

    public enum Issue { NONE, NO_SUPPORT, IRREGULAR, OFF_CENTER, MULTIPLE }

    private static final class Layer {
        private int minX, maxX, minZ, maxZ, count, markers;
        private Set<Cell> dependencies = new HashSet<>();
        private Set<Cell> cells = new HashSet<>();

        private Layer(Cell seed) {
            minX = maxX = seed.x();
            minZ = maxZ = seed.z();
        }

        private void include(Cell cell, boolean hasMarker) {
            cells.add(cell);
            minX = Math.min(minX, cell.x());
            maxX = Math.max(maxX, cell.x());
            minZ = Math.min(minZ, cell.z());
            maxZ = Math.max(maxZ, cell.z());
            count++;
            if (hasMarker) {
                markers++;
            }
        }

        private Fit fit(Cell marker) {
            int size = maxX - minX + 1;
            if (size != maxZ - minZ + 1 || (long) size * size != count) {
                return fallback(marker, Issue.IRREGULAR);
            }
            if (markers > 1) {
                return fallback(marker, Issue.MULTIPLE);
            }
            double x = minX + size / 2.0;
            double z = minZ + size / 2.0;
            if (!centered(marker.x(), marker.z(), x, z)) {
                return fallback(marker, Issue.OFF_CENTER);
            }
            return new Fit(x, marker.y(), z, size, Issue.NONE);
        }
    }
}
