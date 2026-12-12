package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.*;

import java.util.function.BiPredicate;
import org.junit.Test;

public class IrisHatchLayoutTest {
    private NozzleSquare find(int column, int row, BiPredicate<Integer, Integer> sameAxis) {
        return IrisHatchLayout.group((x, y, side) -> sameAxis.test(column + x + side.dx, row + y + side.dz));
    }

    @Test
    public void everyTileFindsTheSameLowerCorner() {
        for (int n : new int[]{1, 2, 3}) {
            for (int y = 0; y < n; ++y) {
                for (int x = 0; x < n; ++x) {
                    assertEquals(new NozzleSquare(n, x, y), find(x, y, (u, v) -> u >= 0 && v >= 0 && u < n && v < n));
                }
            }
        }
    }

    @Test
    public void holesExtensionsAndOversizeGroupsBecomeIndependentDoors() {
        var one = new NozzleSquare(1, 0, 0);
        assertEquals(one, find(0, 0, (x, y) -> x >= 0 && y >= 0 && x + y <= 1));
        assertEquals(one, find(0, 0, (x, y) -> x >= 0 && y >= 0 && x < 3 && y < 3 && (x != 1 || y != 1)));
        assertEquals(one, find(0, 0, (x, y) -> x >= 0 && y >= 0 && x < 3 && y < 3 || x == 3 && y == 2));
        assertEquals(one, find(2, 2, (x, y) -> x >= 0 && y >= 0 && x < 4 && y < 4));
        assertEquals(new NozzleSquare(2, 0, 0), find(0, 0, (x, y) ->
                x >= 0 && y >= 0 && x < 2 && y < 2 || x == 2 && y == 2));
    }

    @Test
    public void signalsAreEdgeTriggeredAndOnlyLastFallingEdgeCloses() {
        assertTrue(IrisHatchLayout.open(false, false, 0, 1));
        assertFalse(IrisHatchLayout.open(true, true, 1, 1));
        assertFalse(IrisHatchLayout.open(false, false, 1, 1));
        assertTrue(IrisHatchLayout.open(false, false, 1, 257));
        assertTrue(IrisHatchLayout.open(true, false, 257, 256));
        assertFalse(IrisHatchLayout.open(true, false, 256, 0));
        assertTrue(IrisHatchLayout.open(false, true, 0, 0));
        assertTrue(IrisHatchLayout.open(true, false, 0, 0));
    }

    @Test
    public void tenTickEaseOutCanReverseMidMotion() {
        float halfway = IrisHatchLayout.fraction(0, true, 5);
        assertEquals(0.75F, halfway, 1e-6);
        assertEquals(1, IrisHatchLayout.fraction(0, true, 10), 0);
        assertEquals(halfway, IrisHatchLayout.fraction(halfway, false, 0), 0);
        assertEquals(0, IrisHatchLayout.fraction(halfway, false, 11), 0);
    }
}
