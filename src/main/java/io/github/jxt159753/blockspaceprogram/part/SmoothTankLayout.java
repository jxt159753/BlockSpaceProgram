package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Visual shells derived from the smooth tank cells of a single hull node. */
public final class SmoothTankLayout {
    private static final int[][] SIDES = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private SmoothTankLayout() {}

    public static Result find(Map<Cell, Tank> tanks) {
        return find(tanks, false);
    }

    public static Result findFairing(Map<Cell, Tank> panels) {
        return find(panels, true);
    }

    private static Result find(Map<Cell, Tank> tanks, boolean allowHollow) {
        var remaining = new HashSet<Cell>();
        var problems = new HashMap<Cell, Problem>();
        tanks.forEach((cell, tank) -> {
            if (tank.vertical()) {
                remaining.add(cell);
            } else {
                problems.put(cell, Problem.HORIZONTAL);
            }
        });

        var layerAt = new HashMap<Cell, Layer>();
        var layers = new ArrayList<Layer>();
        var pending = new ArrayDeque<Cell>();
        var component = new ArrayList<Cell>();
        for (var start : tanks.keySet()) {
            if (!remaining.remove(start)) {
                continue;
            }
            int minX = start.x(), maxX = start.x(), minZ = start.z(), maxZ = start.z();
            pending.add(start);
            while (!pending.isEmpty()) {
                var cell = pending.removeFirst();
                component.add(cell);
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
            boolean square = size == maxZ - minZ + 1;
            boolean hollow = square && allowHollow && size > 2 && component.size() == 4L * (size - 1)
                    && isOutline(component, minX, maxX, minZ, maxZ);
            if (square && (hollow || component.size() == (long) size * size)) {
                int color = tanks.get(new Cell(minX, start.y(), minZ)).color();
                // The hull partition propagates a single marked face across the whole cut.
                boolean bottomClamp = false;
                boolean topClamp = false;
                for (var cell : component) {
                    var tank = tanks.get(cell);
                    bottomClamp |= tank.bottomClamp();
                    topClamp |= tank.topClamp();
                }
                var layer = new Layer(minX, start.y(), minZ, size, color, hollow, bottomClamp, topClamp);
                layers.add(layer);
                component.forEach(cell -> layerAt.put(cell, layer));
            } else {
                component.forEach(cell -> problems.put(cell, Problem.NOT_SQUARE));
            }
            component.clear();
        }

        var offAxis = new HashMap<Layer, Problem>();
        var touchingBelow = new HashMap<Layer, HashSet<Layer>>();
        layerAt.forEach((cell, lower) -> {
            var upper = layerAt.get(new Cell(cell.x(), cell.y() + 1, cell.z()));
            if (upper == null) {
                return;
            }
            if (lower.axis().equals(upper.axis())) {
                if (allowHollow) {
                    touchingBelow.computeIfAbsent(upper, layer -> new HashSet<>()).add(lower);
                }
            } else {
                offAxis.put(lower, Problem.OFF_AXIS_ABOVE);
                offAxis.putIfAbsent(upper, Problem.OFF_AXIS_BELOW);
            }
        });
        layerAt.forEach((cell, layer) -> {
            var problem = offAxis.get(layer);
            if (problem != null) {
                problems.put(cell, problem);
            }
        });

        layers.sort(Comparator.comparingInt(Layer::y).thenComparingInt(Layer::size));
        var columns = new HashMap<Axis, List<Layer>>();
        var shells = new ArrayList<Shell>();
        for (var layer : layers) {
            if (offAxis.containsKey(layer)) {
                continue;
            }
            var stack = columns.computeIfAbsent(layer.axis(), axis -> new ArrayList<>());
            if (!stack.isEmpty()) {
                var lower = stack.getLast();
                var contacts = touchingBelow.get(layer);
                if (lower.y() + 1 != layer.y() || allowHollow && (contacts == null || !contacts.contains(lower))) {
                    addColumn(shells, stack);
                    stack.clear();
                }
            }
            stack.add(layer);
        }
        columns.values().forEach(stack -> addColumn(shells, stack));
        shells.sort(Comparator.comparingInt(Shell::baseY).thenComparingInt(shell -> shell.axis().x2())
                .thenComparingInt(shell -> shell.axis().z2()));
        return new Result(List.copyOf(shells), Map.copyOf(problems));
    }

    private static boolean isOutline(List<Cell> cells, int minX, int maxX, int minZ, int maxZ) {
        return cells.stream().allMatch(cell -> cell.x() == minX || cell.x() == maxX
                || cell.z() == minZ || cell.z() == maxZ);
    }

    private static void addColumn(List<Shell> shells, List<Layer> layers) {
        var seams = new boolean[2 * layers.size() + 1];
        var rings = new ArrayList<Ring>(RevolvedProfile.MAX_RINGS);
        var extended = new ArrayList<Ring>(RevolvedProfile.MAX_RINGS + 2);
        int start = 0;
        for (int i = 0; i < layers.size(); i++) {
            var layer = layers.get(i);
            double radius = layer.radius();
            double lower = i == 0 ? radius : Math.min(radius, layers.get(i - 1).radius());
            double upper = i == layers.size() - 1 ? radius : Math.min(radius, layers.get(i + 1).radius());
            boolean doubleTaper = lower < radius && upper < radius;
            if (lower < radius || upper < radius) {
                seams[2 * i] = true;
                seams[2 * i + 1] = doubleTaper;
                seams[2 * i + 2] = true;
            }
            if (i > 0 && layer.color() != layers.get(i - 1).color()) {
                seams[2 * i] = true;
            }
            extended.clear();
            extended.addAll(rings);
            addLayer(extended, i - start, lower, radius, upper);
            if (extended.size() > RevolvedProfile.MAX_RINGS) {
                addShell(shells, layers, start, i, rings, seams);
                start = i;
                rings.clear();
                addLayer(rings, 0, lower, radius, upper);
            } else {
                var previous = rings;
                rings = extended;
                extended = previous;
            }
        }
        addShell(shells, layers, start, layers.size(), rings, seams);
    }

    private static void addLayer(List<Ring> rings, int height, double lower, double radius, double upper) {
        addRing(rings, new Ring(height, lower));
        if (lower < radius && upper < radius) {
            addRing(rings, new Ring(height + 0.5, radius));
        }
        addRing(rings, new Ring(height + 1, upper));
    }

    private static void addRing(List<Ring> rings, Ring ring) {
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

    private static void addShell(List<Shell> shells, List<Layer> layers, int start, int end, List<Ring> rings,
            boolean[] seams) {
        var heights = new ArrayList<Double>();
        boolean bottomEnd = start == 0;
        boolean topEnd = end == layers.size();
        for (int i = 2 * start + (bottomEnd ? 1 : 0); i <= 2 * end - (topEnd ? 1 : 0); i++) {
            if (seams[i]) {
                heights.add(i / 2.0 - start);
            }
        }
        shells.add(new Shell(List.copyOf(layers.subList(start, end)), new RevolvedProfile(rings),
                List.copyOf(heights), bottomEnd, topEnd));
    }

    public record Cell(int x, int y, int z) {}

    public record Tank(int color, boolean vertical, boolean bottomClamp, boolean topClamp) {
        public Tank(int color, boolean vertical) {
            this(color, vertical, false, false);
        }
    }

    public enum Problem { HORIZONTAL, NOT_SQUARE, OFF_AXIS_ABOVE, OFF_AXIS_BELOW }

    public record Result(List<Shell> shells, Map<Cell, Problem> problems) {}

    public record Axis(int x2, int z2) {
        public double x() {
            return x2 / 2.0;
        }

        public double z() {
            return z2 / 2.0;
        }
    }

    public record Layer(int minX, int y, int minZ, int size, int color, boolean hollow,
            boolean bottomClamp, boolean topClamp) {
        public Layer(int minX, int y, int minZ, int size, int color, boolean hollow) {
            this(minX, y, minZ, size, color, hollow, false, false);
        }

        public Axis axis() {
            return new Axis(2 * minX + size, 2 * minZ + size);
        }

        double radius() {
            return size / 2.0;
        }
    }

    public record Shell(List<Layer> layers, RevolvedProfile profile, List<Double> seams, boolean bottomEnd, boolean topEnd) {
        public Axis axis() {
            return layers.getFirst().axis();
        }

        public int baseY() {
            return layers.getFirst().y();
        }
    }
}
