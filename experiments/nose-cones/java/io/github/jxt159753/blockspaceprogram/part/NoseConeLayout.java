package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayDeque;
import java.util.HashMap;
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
            BiPredicate<Cell, Cell> connected, boolean circumscribed) {
        var fits = new LinkedHashMap<Cell, Fit>();
        var layers = new HashMap<Cell, Layer>();
        for (var marker : markers) {
            var support = new Cell(marker.x(), marker.y() - 1, marker.z());
            if (!structural.test(support)) {
                fits.put(marker, fallback(marker, Issue.NO_SUPPORT));
                continue;
            }
            var layer = layers.get(support);
            if (layer == null) {
                layer = findLayer(support, markers, structural, connected, layers);
            }
            fits.put(marker, layer.fit(marker, circumscribed));
        }
        return fits;
    }

    private static Layer findLayer(Cell support, Set<Cell> markers, Predicate<Cell> structural,
            BiPredicate<Cell, Cell> connected, Map<Cell, Layer> layers) {
        var layer = new Layer(support);
        var pending = new ArrayDeque<Cell>();
        layers.put(support, layer);
        pending.add(support);
        while (!pending.isEmpty()) {
            var cell = pending.remove();
            layer.include(cell, markers.contains(new Cell(cell.x(), cell.y() + 1, cell.z())));
            for (int[] offset : NEIGHBORS) {
                var next = new Cell(cell.x() + offset[0], cell.y(), cell.z() + offset[1]);
                if (!layers.containsKey(next) && structural.test(next) && connected.test(cell, next)) {
                    layers.put(next, layer);
                    pending.add(next);
                }
            }
        }
        return layer;
    }

    private static Fit fallback(Cell marker, Issue issue) {
        return new Fit(marker.x() + 0.5, marker.y(), marker.z() + 0.5, 1, issue);
    }

    public record Cell(int x, int y, int z) {}

    public record Fit(double x, int y, double z, double diameter, Issue issue) {}

    public enum Issue { NONE, NO_SUPPORT, IRREGULAR, OFF_CENTER, MULTIPLE }

    private static final class Layer {
        private int minX, maxX, minZ, maxZ, count, markers;

        private Layer(Cell seed) {
            minX = maxX = seed.x();
            minZ = maxZ = seed.z();
        }

        private void include(Cell cell, boolean hasMarker) {
            minX = Math.min(minX, cell.x());
            maxX = Math.max(maxX, cell.x());
            minZ = Math.min(minZ, cell.z());
            maxZ = Math.max(maxZ, cell.z());
            count++;
            if (hasMarker) {
                markers++;
            }
        }

        private Fit fit(Cell marker, boolean circumscribed) {
            int size = maxX - minX + 1;
            if (size != maxZ - minZ + 1 || (long) size * size != count) {
                return fallback(marker, Issue.IRREGULAR);
            }
            if (markers > 1) {
                return fallback(marker, Issue.MULTIPLE);
            }
            double x = minX + size / 2.0;
            double z = minZ + size / 2.0;
            if (Math.abs(marker.x() + 0.5 - x) > 0.5 || Math.abs(marker.z() + 0.5 - z) > 0.5) {
                return fallback(marker, Issue.OFF_CENTER);
            }
            return new Fit(x, marker.y(), z, circumscribed ? size * Math.sqrt(2) : size, Issue.NONE);
        }
    }
}
