package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Derives visual shells from the marked cells of one hull node. */
public final class SmoothTankLayout {
    private static final int[][] SIDES = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private SmoothTankLayout() {}

    public static List<Shell> find(Map<Cell, Integer> cells) {
        var remaining = new HashSet<>(cells.keySet());
        var layerAt = new HashMap<Cell, Layer>();
        var layers = new ArrayList<Layer>();
        var pending = new ArrayDeque<Cell>();
        for (var start : cells.keySet()) {
            if (!remaining.remove(start)) {
                continue;
            }
            int minX = start.x(), maxX = start.x(), minZ = start.z(), maxZ = start.z();
            int count = 0;
            pending.add(start);
            while (!pending.isEmpty()) {
                var cell = pending.removeFirst();
                count++;
                minX = Math.min(minX, cell.x());
                maxX = Math.max(maxX, cell.x());
                minZ = Math.min(minZ, cell.z());
                maxZ = Math.max(maxZ, cell.z());
                for (var side : SIDES) {
                    var next = new Cell(cell.x() + side[0], cell.y(), cell.z() + side[1]);
                    if (remaining.remove(next)) {
                        pending.add(next);
                    }
                }
            }
            int size = maxX - minX + 1;
            if (size != maxZ - minZ + 1 || count != (long) size * size) {
                continue;
            }
            // The northwest block supplies the color if a test layer mixes dyes.
            var layer = new Layer(minX, start.y(), minZ, size, cells.get(new Cell(minX, start.y(), minZ)));
            layers.add(layer);
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    layerAt.put(new Cell(x, layer.y(), z), layer);
                }
            }
        }

        // Vertically touching squares with different centers both fall back to rounded.
        var invalid = new HashSet<Layer>();
        layerAt.forEach((cell, lower) -> {
            var upper = layerAt.get(new Cell(cell.x(), cell.y() + 1, cell.z()));
            if (upper != null && !lower.axis().equals(upper.axis())) {
                invalid.add(lower);
                invalid.add(upper);
            }
        });

        layers.sort(Comparator.comparingInt(Layer::y).thenComparingInt(Layer::minX).thenComparingInt(Layer::minZ));
        var columns = new HashMap<Axis, List<Layer>>();
        var shells = new ArrayList<Shell>();
        for (var layer : layers) {
            if (invalid.contains(layer)) {
                continue;
            }
            var stack = columns.computeIfAbsent(layer.axis(), axis -> new ArrayList<>());
            if (!stack.isEmpty() && stack.getLast().y() + 1 != layer.y()) {
                shells.add(new Shell(stack));
                stack.clear();
            }
            stack.add(layer);
        }
        for (var stack : columns.values()) {
            shells.add(new Shell(stack));
        }
        shells.sort(Comparator.comparingInt(Shell::baseY).thenComparingInt(shell -> shell.axis().x2())
                .thenComparingInt(shell -> shell.axis().z2()));
        return List.copyOf(shells);
    }

    public enum Transition { TAPER, STEP, MIDPOINTS }

    public record Cell(int x, int y, int z) {}

    public record Axis(int x2, int z2) {
        public double x() {
            return x2 / 2.0;
        }

        public double z() {
            return z2 / 2.0;
        }
    }

    public record Layer(int minX, int y, int minZ, int size, int color) {
        public Axis axis() {
            return new Axis(2 * minX + size, 2 * minZ + size);
        }

        double radius() {
            return size / 2.0;
        }
    }

    public record Shell(List<Layer> layers) {
        public Shell {
            layers = List.copyOf(layers);
        }

        public Axis axis() {
            return layers.getFirst().axis();
        }

        public int baseY() {
            return layers.getFirst().y();
        }

        public RevolvedProfile profile(Transition transition) {
            var rings = new ArrayList<Ring>();
            for (int i = 0; i < layers.size(); i++) {
                double radius = layers.get(i).radius();
                switch (transition) {
                    case TAPER -> {
                        double lower = i == 0 ? radius : Math.min(radius, layers.get(i - 1).radius());
                        double upper = i == layers.size() - 1 ? radius : Math.min(radius, layers.get(i + 1).radius());
                        add(rings, new Ring(i, lower));
                        if (lower < radius && upper < radius) {
                            add(rings, new Ring(i + 0.5, radius));
                        }
                        add(rings, new Ring(i + 1, upper));
                    }
                    case STEP -> {
                        add(rings, new Ring(i, radius));
                        add(rings, new Ring(i + 1, radius));
                    }
                    case MIDPOINTS -> {
                        if (i == 0) {
                            add(rings, new Ring(0, radius));
                        }
                        add(rings, new Ring(i + 0.5, radius));
                        if (i == layers.size() - 1) {
                            add(rings, new Ring(i + 1, radius));
                        }
                    }
                }
            }
            return new RevolvedProfile(rings);
        }

        private static void add(List<Ring> rings, Ring ring) {
            if (!rings.isEmpty() && rings.getLast().equals(ring)) {
                return;
            }
            if (rings.size() >= 2) {
                var a = rings.get(rings.size() - 2);
                var b = rings.getLast();
                if ((b.radius() - a.radius()) * (ring.y() - b.y())
                        == (ring.radius() - b.radius()) * (b.y() - a.y())) {
                    rings.removeLast();
                }
            }
            rings.add(ring);
        }
    }
}
