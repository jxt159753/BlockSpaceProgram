package io.github.jxt159753.blockspaceprogram.part;

/** The vertical taper at one edge of a fairing panel. */
public enum FairingSlope {
    VERTICAL(0, 0), DIAGONAL(1, 0), STEEP_START(0.5, 0), STEEP_END(0.5, 0.5),
    SHALLOW_START(2, 0), SHALLOW_END(2, -1);

    private final double rate;
    private final double offset;

    FairingSlope(double rate, double offset) {
        this.rate = rate;
        this.offset = offset;
    }

    public double inset(double height) {
        return rate * height + offset;
    }

    public enum Cell { AIR, PANEL, OTHER }

    @FunctionalInterface
    public interface Neighborhood {
        Cell at(int x, int y, int z);
    }

    /** Outward is (dx, dz). Step is 1 for the roof and -1 for the underside. */
    public static FairingSlope find(Neighborhood blocks, int dx, int dz, int step) {
        var next = blocks.at(0, step, 0);
        if ((step < 0 && next == Cell.OTHER) || blocks.at(dx, step, dz) == Cell.PANEL) {
            return VERTICAL;
        }
        boolean outer = blocks.at(dx, 0, dz) != Cell.PANEL;
        if (next == Cell.PANEL) {
            if (outer) {
                var beyond = blocks.at(0, 2 * step, 0);
                if (beyond != Cell.PANEL && (step > 0 || beyond == Cell.AIR)
                        && blocks.at(dx, 2 * step, dz) != Cell.PANEL
                        && !reachesLayer(blocks, dx, dz, 0, 2 * step)
                        && reachesLayer(blocks, dx, dz, 1, 2 * step)) {
                    return STEEP_START;
                }
            }
            return VERTICAL;
        }
        if (reachesLayer(blocks, dx, dz, 0, step)) {
            return VERTICAL;
        }
        if (!outer) {
            return blocks.at(2 * dx, 0, 2 * dz) != Cell.PANEL && reachesLayer(blocks, dx, dz, 1, step)
                    ? SHALLOW_END : VERTICAL;
        }
        if (reachesLayer(blocks, dx, dz, 1, step)) {
            return blocks.at(0, -step, 0) == Cell.PANEL && blocks.at(dx, -step, dz) != Cell.PANEL
                    ? STEEP_END : DIAGONAL;
        }
        return blocks.at(-dx, 0, -dz) == Cell.PANEL && reachesLayer(blocks, dx, dz, 2, step)
                ? SHALLOW_START : DIAGONAL;
    }

    private static boolean reachesLayer(Neighborhood blocks, int dx, int dz, int setback, int height) {
        int x = -setback * dx, z = -setback * dz;
        if (blocks.at(x, height, z) == Cell.PANEL) {
            return true;
        }
        // A corner can step inward on both axes. Follow this layer's edge to find the next layer.
        for (int sign = -1; sign <= 1; sign += 2) {
            int tx = sign * dz, tz = sign * dx;
            for (int offset = 1; offset <= 2 && blocks.at(tx * offset, 0, tz * offset) == Cell.PANEL; offset++) {
                if (blocks.at(x + tx * offset, height, z + tz * offset) == Cell.PANEL) {
                    return true;
                }
            }
        }
        return false;
    }
}
