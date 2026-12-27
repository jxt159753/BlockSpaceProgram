package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Fits docking markers in the block grid of one hull node. */
public final class DockingRingLayout {
    static final int MAX_SIZE = 5;
    private static final Face[] SIDES = Face.values();
    private static final Comparator<Cell> CELL_ORDER = Comparator.comparingInt(Cell::x)
            .thenComparingInt(Cell::y).thenComparingInt(Cell::z);

    private DockingRingLayout() {}

    static Result find(Map<Cell, Face> markers, Predicate<Cell> hull) {
        return find(markers, hull, (cells, square) -> {});
    }

    static void visitSquares(Map<Cell, Face> markers, BiConsumer<List<Cell>, Square> visitor) {
        find(markers, cell -> false, visitor);
    }

    private static Result find(Map<Cell, Face> markers, Predicate<Cell> hull, BiConsumer<List<Cell>, Square> visitor) {
        var ports = new ArrayList<Port>();
        var rejected = new ArrayList<Rejected>();
        var remaining = new HashSet<>(markers.keySet());
        var pending = new ArrayDeque<Cell>();
        for (var start : markers.keySet().stream().sorted(CELL_ORDER).toList()) {
            if (!remaining.remove(start)) {
                continue;
            }
            var normal = markers.get(start);
            var cells = new ArrayList<Cell>();
            int minU = normal.u(start), maxU = minU;
            int minV = normal.v(start), maxV = minV;
            pending.add(start);
            while (!pending.isEmpty()) {
                var cell = pending.removeFirst();
                cells.add(cell);
                minU = Math.min(minU, normal.u(cell));
                maxU = Math.max(maxU, normal.u(cell));
                minV = Math.min(minV, normal.v(cell));
                maxV = Math.max(maxV, normal.v(cell));
                for (var side : SIDES) {
                    if (side.axis != normal.axis) {
                        var neighbor = cell.relative(side);
                        if (markers.get(neighbor) == normal && remaining.remove(neighbor)) {
                            pending.add(neighbor);
                        }
                    }
                }
            }

            int size = maxU - minU + 1;
            var square = new Square(normal, normal.depth(start), minU, minV, size);
            var problem = size != maxV - minV + 1 ? Problem.NOT_SQUARE : square.problem(cells.size(), markers, hull);
            if (problem == null) {
                visitor.accept(cells, square);
                ports.add(square.port(cells.size() != size * size));
            } else {
                rejected.add(new Rejected(List.copyOf(cells), problem));
            }
        }
        return new Result(List.copyOf(ports), List.copyOf(rejected));
    }

    public record Cell(int x, int y, int z) {
        Cell relative(Face face) {
            return new Cell(x + face.x, y + face.y, z + face.z);
        }
    }

    record Port(double x, double y, double z, Face normal, int size, boolean hollow) {}

    public record Rejected(List<Cell> cells, Problem problem) {}

    record Result(List<Port> ports, List<Rejected> rejected) {}

    public enum Problem { NOT_SQUARE, SIZE, PATTERN, BLOCKED }

    private enum Axis { X, Y, Z }

    enum Face {
        DOWN(Axis.Y, 0, -1, 0), UP(Axis.Y, 0, 1, 0), NORTH(Axis.Z, 0, 0, -1),
        SOUTH(Axis.Z, 0, 0, 1), WEST(Axis.X, -1, 0, 0), EAST(Axis.X, 1, 0, 0);

        private final Axis axis;
        private final int x, y, z;

        Face(Axis axis, int x, int y, int z) {
            this.axis = axis;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private int depth(Cell cell) {
            return switch (axis) {
                case X -> cell.x();
                case Y -> cell.y();
                case Z -> cell.z();
            };
        }

        int u(Cell cell) {
            return axis == Axis.X ? cell.y() : cell.x();
        }

        int v(Cell cell) {
            return axis == Axis.Z ? cell.y() : cell.z();
        }

        private Cell cell(int depth, int u, int v) {
            return switch (axis) {
                case X -> new Cell(depth, u, v);
                case Y -> new Cell(u, depth, v);
                case Z -> new Cell(u, v, depth);
            };
        }
    }

    record Square(Face normal, int depth, int u, int v, int size) {
        Problem problem(int count, Map<Cell, Face> markers, Predicate<Cell> hull) {
            if (size > MAX_SIZE) {
                return Problem.SIZE;
            }
            boolean hollow = count != size * size;
            if (hollow && (size < 3 || count != 4 * (size - 1))) {
                return Problem.PATTERN;
            }
            boolean blocked = false;
            for (int du = 0; du < size; du++) {
                for (int dv = 0; dv < size; dv++) {
                    var cell = normal.cell(depth, u + du, v + dv);
                    if (hollow) {
                        boolean edge = du == 0 || dv == 0 || du == size - 1 || dv == size - 1;
                        if (markers.get(cell) != (edge ? normal : null)) {
                            return Problem.PATTERN;
                        }
                    }
                    blocked |= hull.test(cell.relative(normal));
                }
            }
            return blocked ? Problem.BLOCKED : null;
        }

        Port port(boolean hollow) {
            double surface = depth + (normal.x + normal.y + normal.z > 0 ? 1.0 : 0.0);
            double centerU = u + size / 2.0, centerV = v + size / 2.0;
            return switch (normal.axis) {
                case X -> new Port(surface, centerU, centerV, normal, size, hollow);
                case Y -> new Port(centerU, surface, centerV, normal, size, hollow);
                case Z -> new Port(centerU, centerV, surface, normal, size, hollow);
            };
        }
    }
}
