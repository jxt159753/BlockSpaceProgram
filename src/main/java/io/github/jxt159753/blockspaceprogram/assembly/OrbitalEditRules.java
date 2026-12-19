package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.ToIntFunction;

/** All positions are on the design grid, never rounded world positions. */
final class OrbitalEditRules {
    static final int BATCH_TICKS = 20;
    static final int TIMEOUT_TICKS = 100;
    static final int MAX_CHANGES = 256;
    static final int MAX_PENDING = 1024;
    static final int MAX_OFFSET = 2047;
    static final int SNAPSHOT_SLICE = 15 * 1024;

    private OrbitalEditRules() {}

    enum Failure {
        NONE, UNAVAILABLE, ENGINE, SPIN, JOINT, CAPTURE, OWNER, SEGMENT, BLOCK, LIMIT, CHANGED, TIMEOUT, BUSY
    }

    static Failure flight(boolean localOrbit, boolean landed, double angularSpeed, boolean thrust,
            boolean movingJoint, boolean softCapture) {
        if (softCapture) return Failure.CAPTURE;
        if (thrust) return Failure.ENGINE;
        if (!(angularSpeed >= 0 && angularSpeed < 0.05)) return Failure.SPIN;
        if (movingJoint) return Failure.JOINT;
        return localOrbit || landed ? Failure.NONE : Failure.UNAVAILABLE;
    }

    static boolean permitted(boolean ownerOrTeam, boolean admin, boolean canBuild) {
        return canBuild && (ownerOrTeam || admin);
    }

    static Failure material(boolean changesSegments, boolean singleCell, boolean canCapture) {
        if (changesSegments) return Failure.SEGMENT;
        return singleCell && canCapture ? Failure.NONE : Failure.BLOCK;
    }

    static boolean canReserve(int count, int reserved, boolean creative) {
        return count > 0 && (creative || count > reserved);
    }

    static boolean validDelta(long base, long next, int count) {
        return base >= 0 && next > base && next == base + 1 && count > 0 && count <= MAX_CHANGES;
    }

    record Cell(int x, int y, int z) {
        boolean inRange() {
            return between(x) && between(y) && between(z);
        }

        private static boolean between(int v) {
            return v >= -MAX_OFFSET && v <= MAX_OFFSET;
        }

        Cell plus(Cell delta) {
            return new Cell(x + delta.x, y + delta.y, z + delta.z);
        }

        // The docking plane may be fractional on a part. Reserve the whole opening, including a hollow ring.
        boolean blocksPort(double cx, double cy, double cz, int nx, int ny, int nz, double width) {
            double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz;
            double distance = dx * nx + dy * ny + dz * nz;
            double limit = (1 + width) * 0.5;
            return distance > -0.5 && distance < 1.5
                    && (nx != 0 || Math.abs(dx) < limit)
                    && (ny != 0 || Math.abs(dy) < limit)
                    && (nz != 0 || Math.abs(dz) < limit);
        }
    }

    private static final Cell[] SIDES = {
            new Cell(1, 0, 0), new Cell(-1, 0, 0), new Cell(0, 1, 0),
            new Cell(0, -1, 0), new Cell(0, 0, 1), new Cell(0, 0, -1)
    };

    static Failure placement(Cell cell, int node, int size, int limit, ToIntFunction<Cell> owner, boolean blocksPort) {
        if (size >= limit) return Failure.LIMIT;
        if (owner.applyAsInt(cell) != -1) return Failure.BLOCK;
        if (blocksPort) return Failure.SEGMENT;
        boolean supported = false;
        for (var side : SIDES) {
            int next = owner.applyAsInt(cell.plus(side));
            if (next == node) supported = true;
            else if (next != -1) return Failure.SEGMENT;
        }
        return supported ? Failure.NONE : Failure.SEGMENT;
    }

    static boolean intersectsWall(double x, double z, double minRadius, double maxRadius) {
        double nearest = Math.hypot(Math.max(0, Math.abs(x) - 0.5), Math.max(0, Math.abs(z) - 0.5));
        double farthest = Math.hypot(Math.abs(x) + 0.5, Math.abs(z) + 0.5);
        return nearest < maxRadius && farthest > minRadius;
    }

    /** Called on the final batch after removing blocks. Diagonals do not hold a node together. */
    static boolean connected(Set<Cell> occupied) {
        if (occupied.isEmpty()) return false;
        var remaining = new HashSet<>(occupied);
        var pending = new ArrayDeque<Cell>();
        var first = occupied.iterator().next();
        remaining.remove(first);
        pending.add(first);
        while (!pending.isEmpty()) {
            var cell = pending.remove();
            for (var side : SIDES) {
                var next = cell.plus(side);
                if (remaining.remove(next)) pending.add(next);
            }
        }
        return remaining.isEmpty();
    }

    static boolean canProcess(long elapsedNanos, double budgetMillis, int processed, boolean large) {
        return processed == 0 || !large && elapsedNanos < budgetMillis * 1_000_000;
    }
}
