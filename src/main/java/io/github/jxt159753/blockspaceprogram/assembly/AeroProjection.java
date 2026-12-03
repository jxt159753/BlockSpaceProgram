package io.github.jxt159753.blockspaceprogram.assembly;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.EnumMap;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Six orthographic silhouettes in ship coordinates. The windward side faces the ship's air velocity. */
final class AeroProjection {
    private static final int CELLS_PER_BLOCK = 4;
    private static final double CELL_WIDTH = 1.0 / CELLS_PER_BLOCK;
    private static final double CELL_AREA = CELL_WIDTH * CELL_WIDTH;
    private static final Side[] SIDES = Side.values();

    private final Surface[] surfaces = new Surface[SIDES.length];

    private AeroProjection(int nodeCount) {
        for (Side side : SIDES) {
            surfaces[side.ordinal()] = new Surface(nodeCount);
        }
    }

    double area(Side side) {
        return surfaces[side.ordinal()].area;
    }

    double exposedArea(Side side, int node) {
        return surfaces[side.ordinal()].nodeAreas[node];
    }

    double area(Vector3dc windward) {
        double area = 0;
        for (int axis = 0; axis < 3; axis++) {
            double component = windward.get(axis);
            area += Math.abs(component) * surface(axis, component).area;
        }
        return area;
    }

    double exposedArea(Vector3dc windward, int node) {
        double area = 0;
        for (int axis = 0; axis < 3; axis++) {
            double component = windward.get(axis);
            area += Math.abs(component) * surface(axis, component).nodeAreas[node];
        }
        return area;
    }

    double dragArea(Vector3dc windward) {
        double area = 0;
        for (int axis = 0; axis < 3; axis++) {
            double component = windward.get(axis);
            if (component != 0) {
                area += Math.abs(component) * surface(axis, component).dragArea;
            }
        }
        return area;
    }

    double dragForce(Vector3dc windward, double density, double speed, double forceLimit) {
        return Math.min(0.5 * density * dragArea(windward) * speed * speed, forceLimit);
    }

    Vector3d centerOfPressure(Vector3dc windward, Vector3d result) {
        result.zero();
        double area = 0;
        for (int axis = 0; axis < 3; axis++) {
            double component = windward.get(axis);
            double weight = Math.abs(component);
            Surface surface = surface(axis, component);
            result.fma(weight, surface.firstMoment);
            area += weight * surface.area;
        }
        return area > 0 ? result.div(area) : result;
    }

    void addDragMoment(Vector3dc windward, Vector3dc force, Vector3dc massCenter, double torqueTime, Vector3d moment) {
        if (torqueTime > 0 && force.lengthSquared() > 0) {
            Vector3d arm = centerOfPressure(windward, new Vector3d()).sub(massCenter);
            moment.fma(torqueTime, arm.cross(force));
        }
    }

    private Surface surface(int axis, double component) {
        return surfaces[Side.of(axis, component).ordinal()];
    }

    enum Side {
        POS_X(0, 1), NEG_X(0, -1), POS_Y(1, 1), NEG_Y(1, -1), POS_Z(2, 1), NEG_Z(2, -1);

        final int axis;
        final int sign;
        final int uAxis;
        final int vAxis;

        Side(int axis, int sign) {
            this.axis = axis;
            this.sign = sign;
            uAxis = (axis + 1) % 3;
            vAxis = (axis + 2) % 3;
        }

        static Side of(int axis, double component) {
            return SIDES[2 * axis + (component < 0 ? 1 : 0)];
        }

        int depth(int x, int y, int z) {
            return coordinate(axis, x, y, z);
        }

        int u(int x, int y, int z) {
            return coordinate(uAxis, x, y, z);
        }

        int v(int x, int y, int z) {
            return coordinate(vAxis, x, y, z);
        }

        private static int coordinate(int axis, int x, int y, int z) {
            return switch (axis) {
                case 0 -> x;
                case 1 -> y;
                default -> z;
            };
        }
    }

    static final class Grid {
        private final EnumMap<Side, Long2ObjectOpenHashMap<Face>> faces = new EnumMap<>(Side.class);

        Grid() {
            for (Side side : SIDES) {
                faces.put(side, new Long2ObjectOpenHashMap<>());
            }
        }

        void addBlock(int x, int y, int z, int width, int node, double coefficient) {
            addBox(x, y, z, width, width, width, node, coefficient);
        }

        void addBox(int x, int y, int z, int sizeX, int sizeY, int sizeZ, int node, double coefficient) {
            for (Side side : SIDES) {
                int depth = side.depth(x, y, z) + (side.sign > 0 ? side.depth(sizeX, sizeY, sizeZ) : 0);
                addFace(side, depth, side.u(x, y, z), side.v(x, y, z), side.u(sizeX, sizeY, sizeZ),
                        side.v(sizeX, sizeY, sizeZ), node, coefficient);
            }
        }

        void addFace(Side side, int depth, int u, int v, int width, int node, double coefficient) {
            addFace(side, depth, u, v, width, width, node, coefficient);
        }

        private void addFace(Side side, int depth, int u, int v, int width, int height, int node, double coefficient) {
            var plane = faces.get(side);
            Face face = null;
            for (int i = u; i < u + width; i++) {
                for (int j = v; j < v + height; j++) {
                    long key = columnKey(i, j);
                    var current = plane.get(key);
                    if (current == null || inFront(side, depth, node, current.depth(), current.node())) {
                        if (face == null) {
                            face = new Face(depth, node, coefficient);
                        }
                        plane.put(key, face);
                    }
                }
            }
        }

        /** Integrate the unblocked area of a rectangle parallel to this projection. */
        double visibleFraction(Side side, double depth, double u0, double v0, double u1, double v1) {
            var plane = faces.get(side);
            double area = (u1 - u0) * (v1 - v0);
            if (plane.isEmpty() || !(area > 0)) {
                return 1;
            }
            int minU = (int) Math.floor(u0 * CELLS_PER_BLOCK);
            int minV = (int) Math.floor(v0 * CELLS_PER_BLOCK);
            int maxU = (int) Math.ceil(u1 * CELLS_PER_BLOCK);
            int maxV = (int) Math.ceil(v1 * CELLS_PER_BLOCK);
            double blocked = 0;
            if ((maxU - (double) minU) * (maxV - (double) minV) <= plane.size()) {
                for (int u = minU; u < maxU; u++) {
                    for (int v = minV; v < maxV; v++) {
                        var face = plane.get(columnKey(u, v));
                        if (face != null && (face.depth() * CELL_WIDTH - depth) * side.sign > 1e-9) {
                            blocked += tileOverlap(u, u0, u1) * tileOverlap(v, v0, v1);
                        }
                    }
                }
            } else {
                var iterator = plane.long2ObjectEntrySet().fastIterator();
                while (iterator.hasNext()) {
                    var entry = iterator.next();
                    if ((entry.getValue().depth() * CELL_WIDTH - depth) * side.sign > 1e-9) {
                        long key = entry.getLongKey();
                        blocked += tileOverlap((int) (key >> 32), u0, u1) * tileOverlap((int) key, v0, v1);
                    }
                }
            }
            return Math.clamp(1 - blocked / area, 0, 1);
        }

        private static double tileOverlap(int cell, double start, double end) {
            return Math.max(0, Math.min(end, (cell + 1.0) * CELL_WIDTH) - Math.max(start, cell * CELL_WIDTH));
        }

        private static boolean inFront(Side side, int depth, int node, int otherDepth, int otherNode) {
            return depth * side.sign > otherDepth * side.sign || depth == otherDepth && node < otherNode;
        }

        private static long columnKey(int u, int v) {
            return ((long) u << 32) | (v & 0xffffffffL);
        }

        private void forEachFace(Side side, FaceVisitor visitor) {
            var iterator = faces.get(side).long2ObjectEntrySet().fastIterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                long key = entry.getLongKey();
                visitor.accept((int) (key >> 32), (int) key, entry.getValue());
            }
        }

        AeroProjection summarize(int nodeCount) {
            return summarize(nodeCount, null);
        }

        /** Summarizes quarter-block faces with an optional silhouette in whole-block coordinates. */
        AeroProjection summarize(int nodeCount, @Nullable Grid fullBlocks) {
            var projection = new AeroProjection(nodeCount);
            for (Side side : SIDES) {
                var surface = projection.surfaces[side.ordinal()];
                if (fullBlocks == null || fullBlocks.faces.get(side).isEmpty()) {
                    forEachFace(side, (u, v, face) -> surface.addCell(side, u, v, face));
                    continue;
                }
                summarizeWithBlocks(side, surface, fullBlocks);
            }
            return projection;
        }

        private void summarizeWithBlocks(Side side, Surface surface, Grid fullBlocks) {
            var blockPlane = fullBlocks.faces.get(side);
            var covered = new Long2IntOpenHashMap();
            forEachFace(side, (u, v, face) -> {
                long key = columnKey(Math.floorDiv(u, CELLS_PER_BLOCK), Math.floorDiv(v, CELLS_PER_BLOCK));
                var block = blockPlane.get(key);
                if (block != null) {
                    if (inFront(side, block.depth() * CELLS_PER_BLOCK, block.node(), face.depth(), face.node())) {
                        return;
                    }
                    int bit = Math.floorMod(u, CELLS_PER_BLOCK) * CELLS_PER_BLOCK + Math.floorMod(v, CELLS_PER_BLOCK);
                    covered.put(key, covered.get(key) | (1 << bit));
                }
                surface.addCell(side, u, v, face);
            });
            // Count a whole-block face in one step unless finer geometry covers part of it.
            fullBlocks.forEachFace(side, (u, v, face) ->
                    surface.addBlock(side, u, v, face, covered.get(columnKey(u, v))));
        }
    }

    @FunctionalInterface
    private interface FaceVisitor {
        void accept(int u, int v, Face face);
    }

    record Face(int depth, int node, double coefficient) {}

    private static final class Surface {
        final double[] nodeAreas;
        final Vector3d firstMoment = new Vector3d();
        double area;
        double dragArea;

        Surface(int nodeCount) {
            nodeAreas = new double[nodeCount];
        }

        void addCell(Side side, int u, int v, Face face) {
            add(side, face, CELL_AREA, face.depth() * CELL_WIDTH, (u + 0.5) * CELL_WIDTH, (v + 0.5) * CELL_WIDTH);
        }

        void addBlock(Side side, int u, int v, Face face, int covered) {
            if (covered == 0) {
                add(side, face, 1, face.depth(), u + 0.5, v + 0.5);
                return;
            }
            for (int i = 0; i < CELLS_PER_BLOCK; i++) {
                for (int j = 0; j < CELLS_PER_BLOCK; j++) {
                    if ((covered & (1 << (i * CELLS_PER_BLOCK + j))) == 0) {
                        double localU = u + (i + 0.5) * CELL_WIDTH;
                        double localV = v + (j + 0.5) * CELL_WIDTH;
                        add(side, face, CELL_AREA, face.depth(), localU, localV);
                    }
                }
            }
        }

        private void add(Side side, Face face, double area, double depth, double u, double v) {
            this.area += area;
            dragArea += face.coefficient() * area;
            nodeAreas[face.node()] += area;
            firstMoment.setComponent(side.axis, firstMoment.get(side.axis) + depth * area);
            firstMoment.setComponent(side.uAxis, firstMoment.get(side.uAxis) + u * area);
            firstMoment.setComponent(side.vAxis, firstMoment.get(side.vAxis) + v * area);
        }
    }
}
