package io.github.jxt159753.blockspaceprogram.client;

import org.jetbrains.annotations.Nullable;

/** Classifies the face-connected component in nozzle-local coordinates. */
record NozzleSquare(int size, int column, int row) {
    private static final int REACH = 2;
    private static final int WINDOW = 2 * REACH + 1;
    private static final Side[] SIDES = Side.values();

    static @Nullable NozzleSquare find(Connections connections) {
        int[] queue = new int[9];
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
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;
        return width == depth && count == width * depth ? new NozzleSquare(width, -minX, -minZ) : null;
    }

    static boolean inRange(int x, int z) {
        return Math.abs(x) <= REACH && Math.abs(z) <= REACH;
    }

    private static int index(int x, int z) {
        return (z + REACH) * WINDOW + x + REACH;
    }

    @FunctionalInterface
    interface Connections {
        boolean has(int x, int z, Side side);
    }

    enum Side {
        NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

        final int dx;
        final int dz;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }
    }
}
