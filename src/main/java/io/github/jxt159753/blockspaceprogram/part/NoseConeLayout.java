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

    /** The marker is above the deck for a nose and below it for a shield. */
    public enum Mount {
        NOSE(1), SHIELD(-1);

        private final int offset;

        Mount(int offset) {
            this.offset = offset;
        }
    }

    public static Map<Cell, Fit> fit(Set<Cell> markers, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected) {
        var fits = new LinkedHashMap<Cell, Fit>();
        match(markers, markers::contains, structural, connected).forEach((marker, match) -> fits.put(marker, match.fit()));
        return fits;
    }

    public static Map<Cell, Match> match(Set<Cell> targets, Predicate<Cell> hasMarker, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected) {
        return match(Mount.NOSE, targets, hasMarker, structural, connected);
    }

    public static Map<Cell, Match> match(Mount mount, Set<Cell> targets, Predicate<Cell> hasMarker,
            Predicate<Cell> structural, BiPredicate<Cell, Cell> connected) {
        var matches = new LinkedHashMap<Cell, Match>();
        var layers = new HashMap<Cell, Layer>();
        for (var marker : targets) {
            var support = new Cell(marker.x(), marker.y() - mount.offset, marker.z());
            if (!structural.test(support)) {
                matches.put(marker, new Match(fallback(marker, Issue.NO_SUPPORT), Set.of(support), Set.of()));
                continue;
            }
            var layer = layers.get(support);
            if (layer == null) {
                layer = findLayer(mount, support, hasMarker, structural, connected, layers);
            }
            matches.put(marker, new Match(layer.fit(mount, marker), layer.dependencies, layer.cells));
        }
        return matches;
    }

    private static Layer findLayer(Mount mount, Cell support, Predicate<Cell> hasMarker, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected, Map<Cell, Layer> layers) {
        var layer = new Layer(support);
        var pending = new ArrayDeque<Cell>();
        layers.put(support, layer);
        pending.add(support);
        while (!pending.isEmpty()) {
            var cell = pending.remove();
            var marker = new Cell(cell.x(), cell.y() + mount.offset, cell.z());
            layer.dependencies.add(cell);
            layer.dependencies.add(marker);
            layer.include(cell, hasMarker.test(marker));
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

        private Fit fit(Mount mount, Cell marker) {
            int size = maxX - minX + 1;
            boolean square = size == maxZ - minZ + 1 && (long) size * size == count;
            if (markers > 1 && (square || mount == Mount.SHIELD)) {
                return fallback(marker, Issue.MULTIPLE);
            }
            double x = minX + size / 2.0;
            double z = minZ + size / 2.0;
            if (square && centered(marker.x(), marker.z(), x, z)) {
                return new Fit(x, marker.y(), z, size, Issue.NONE);
            }
            if (mount == Mount.NOSE) {
                return fallback(marker, square ? Issue.OFF_CENTER : Issue.IRREGULAR);
            }
            // On an asymmetric deck the axis stays at the marker, even for an off-centre square.
            double axisX = marker.x() + 0.5, axisZ = marker.z() + 0.5;
            var layer = cells.stream().map(cell -> new HullLayerRadius.Cell(cell.x(), cell.z())).toList();
            return new Fit(axisX, marker.y(), axisZ, 2 * HullLayerRadius.fit(layer, axisX, axisZ), Issue.NONE);
        }
    }
}
