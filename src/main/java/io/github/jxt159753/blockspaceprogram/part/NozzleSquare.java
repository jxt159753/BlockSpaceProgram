package io.github.jxt159753.blockspaceprogram.part;

import org.jetbrains.annotations.Nullable;

/** Classifies the face-connected component in nozzle-local coordinates. */
public record NozzleSquare(int size, int column, int row) {
    public static final int MAX_SIDE = 3;
    private static final int REACH = MAX_SIDE - 1;
    private static final int WINDOW = 2 * REACH + 1;
    private static final Side[] SIDES = Side.values();

    static int sideLength(int width, int height, int count) {
        return width <= MAX_SIDE && width == height && count == width * height ? width : 0;
    }

    public static @Nullable NozzleSquare find(Connections connections) {
        int[] queue = new int[MAX_SIDE * MAX_SIDE];
        queue[0] = index(0, 0);
        int visited = 1 << queue[0];
        int count = 1;
        int minX = 0, maxX = 0, minZ = 0, maxZ = 0;
        for (int head = 0; head < count; head++) {
            int x = queue[head] % WINDOW - REACH;
            int z = queue[head] / WINDOW - REACH;
            for (Side side : SIDES) {
                int nextX = x + side.dx;
                int nextZ = z + side.dz;
                boolean inRange = inRange(nextX, nextZ);
                int bit = inRange ? 1 << index(nextX, nextZ) : 0;
                if ((visited & bit) != 0 || !connections.has(x, z, side)) {
                    continue;
                }
                if (!inRange || count == queue.length) {
                    return null;
                }
                minX = Math.min(minX, nextX);
                maxX = Math.max(maxX, nextX);
                minZ = Math.min(minZ, nextZ);
                maxZ = Math.max(maxZ, nextZ);
                if (maxX - minX > REACH || maxZ - minZ > REACH) {
                    return null;
                }
                visited |= bit;
                queue[count++] = index(nextX, nextZ);
            }
        }
        int size = sideLength(maxX - minX + 1, maxZ - minZ + 1, count);
        return size == 0 ? null : new NozzleSquare(size, -minX, -minZ);
    }

    public static boolean inRange(int x, int z) {
        return Math.abs(x) <= REACH && Math.abs(z) <= REACH;
    }

    private static int index(int x, int z) {
        return (z + REACH) * WINDOW + x + REACH;
    }

    @FunctionalInterface
    public interface Connections {
        boolean has(int x, int z, Side side);
    }

    public enum Side {
        NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

        public final int dx;
        public final int dz;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }
    }
}
