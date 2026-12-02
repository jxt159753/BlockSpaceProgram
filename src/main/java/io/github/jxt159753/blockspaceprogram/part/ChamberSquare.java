package io.github.jxt159753.blockspaceprogram.part;

import java.util.function.IntFunction;

/** Classifies the chambers directly behind a square nozzle, in row-major order. */
public final class ChamberSquare {
    public static final int INVALID = -1;

    private ChamberSquare() {}

    public static int sideLength(int nozzleSide, IntFunction<?> chamberBlockAt) {
        int cells = nozzleSide * nozzleSide;
        Object block = null;
        int count = 0;
        boolean centerOccupied = false;
        for (int cell = 0; cell < cells; cell++) {
            Object chamber = chamberBlockAt.apply(cell);
            if (chamber == null) {
                continue;
            }
            if (block != null && chamber != block) {
                return INVALID;
            }
            block = chamber;
            count++;
            centerOccupied |= cell == cells / 2;
        }
        if (count == 0 || count == cells) {
            return count == 0 ? 0 : nozzleSide;
        }
        return nozzleSide == 3 && count == 1 && centerOccupied ? 1 : INVALID;
    }
}
