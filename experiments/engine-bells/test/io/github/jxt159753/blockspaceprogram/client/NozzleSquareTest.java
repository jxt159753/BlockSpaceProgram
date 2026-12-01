package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class NozzleSquareTest {
    @Test
    public void everyCellChoosesItsSlice() {
        for (int size = 1; size <= 3; size++) {
            int n = size;
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    int column = x;
                    int row = z;
                    var piece = NozzleSquare.find((dx, dz, side) -> {
                        int otherX = column + dx + side.dx;
                        int otherZ = row + dz + side.dz;
                        return otherX >= 0 && otherX < n && otherZ >= 0 && otherZ < n;
                    });
                    assertEquals(new NozzleSquare(size, column, row), piece);
                }
            }
        }
    }

    @Test
    public void diagonalContactDoesNotJoinTwoComponents() {
        assertEquals(new NozzleSquare(1, 0, 0), piece(0, 0, "#.", ".#"));
    }

    @Test
    public void incompleteAndRectangularComponentsUseBoxModels() {
        assertNull(piece(0, 0, "##", "#."));
        assertNull(piece(1, 0, "###", "###"));
        assertNull(piece(0, 1, "###", "#.#", "###"));
    }

    @Test
    public void rejectsProtrusionBeyondTheTwoCellWindow() {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                assertNull(piece(x, z, "###.", "####", "###."));
            }
        }
    }

    private static NozzleSquare piece(int x, int z, String... cells) {
        return NozzleSquare.find((dx, dz, side) -> {
            int row = z + dz + side.dz;
            int column = x + dx + side.dx;
            return row >= 0 && row < cells.length && column >= 0 && column < cells[row].length()
                    && cells[row].charAt(column) == '#';
        });
    }
}
