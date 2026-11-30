package io.github.jxt159753.blockspaceprogram.part;

import static io.github.jxt159753.blockspaceprogram.part.FairingSlope.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.junit.Test;

public class FairingSlopeTest {
    @Test
    public void alignedAndExpandingLayersStayVertical() {
        expect(VERTICAL, cells(pos(0, 1)));
        expect(VERTICAL, cells(pos(1, 1), pos(-1, 1)));
    }

    @Test
    public void oneCellInsetAfterOneLayerIsDiagonal() {
        expect(DIAGONAL, cells(pos(-1, 1)));
        expect(DIAGONAL, cells(pos(-1, 1), pos(0, -1), pos(1, -1)));
    }

    @Test
    public void matchingLayersUseBothHalvesOfTheSteepSlope() {
        expect(STEEP_START, cells(pos(0, 1), pos(-1, 2)));
        expect(STEEP_END, cells(pos(0, -1), pos(-1, 1)));
        expect(VERTICAL, cells(pos(0, 1), pos(0, 2), pos(-1, 2)));
        expect(DIAGONAL, cells(pos(0, -1)));
    }

    @Test
    public void twoCellInsetUsesBothHalvesOfTheShallowSlope() {
        expect(SHALLOW_START, cells(pos(-1, 0), pos(-2, 1)));
        expect(SHALLOW_END, cells(pos(1, 0), pos(-1, 1)));
        expect(DIAGONAL, cells(pos(-2, 1)));
        expect(VERTICAL, cells(pos(1, 0), pos(2, 0), pos(-1, 1)));
    }

    @Test
    public void cornersMatchSetbacksThatMoveAlongBothAxes() {
        expect(STEEP_END, cells(pos(0, -1), new Position(0, 0, -1), new Position(-1, 1, -1)));
        expect(SHALLOW_START, cells(pos(-1, 0), new Position(0, 0, -1), new Position(0, 0, -2),
                new Position(-2, 1, -2)));
        expect(VERTICAL, cells(pos(1, 0), new Position(0, 0, -1), new Position(0, 1, -1), new Position(-1, 1, -1)));
        expect(VERTICAL, cells(pos(0, 1), new Position(0, 0, -1), new Position(0, 2, -1), new Position(-1, 2, -1)));
    }

    @Test
    public void aWiderSetbackBevelsOnlyTheOuterCell() {
        expect(DIAGONAL, cells(pos(-1, 0), pos(-2, 0)));
        expect(VERTICAL, cells(pos(1, 0), pos(-1, 0)));
        expect(VERTICAL, cells(pos(1, 0), pos(2, 0), pos(-2, 1)));
    }

    @Test
    public void exposedEdgesTaperAtTheTip() {
        Neighborhood single = cells();
        for (int[] outward : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            assertEquals(DIAGONAL, find(single, outward[0], outward[1], 1));
        }
        Neighborhood corner = cells(pos(-1, 0), new Position(0, 0, -1), new Position(-1, 0, -1));
        assertEquals(DIAGONAL, find(corner, 1, 0, 1));
        assertEquals(DIAGONAL, find(corner, 0, 1, 1));
        assertEquals(VERTICAL, find(corner, -1, 0, 1));
        assertEquals(VERTICAL, find(corner, 0, -1, 1));
    }

    @Test
    public void solidSupportKeepsTheBottomFlat() {
        assertEquals(VERTICAL, find((x, y, z) -> Cell.OTHER, 1, 0, -1));
        assertEquals(DIAGONAL, find((x, y, z) -> Cell.OTHER, 1, 0, 1));
        var panels = cells(pos(0, -1), pos(-1, -2));
        Neighborhood twoLayers = (x, y, z) -> x == 0 && y == -2 ? Cell.OTHER : panels.at(x, y, z);
        assertEquals(VERTICAL, find(twoLayers, 1, 0, -1));
    }

    private static void expect(FairingSlope expected, Neighborhood cells) {
        assertEquals(expected, find(cells, 1, 0, 1));
        assertEquals(expected, find((x, y, z) -> cells.at(x, -y, z), 1, 0, -1));
        assertEquals(expected, find((x, y, z) -> cells.at(-z, y, x), 0, -1, 1));
    }

    private static Neighborhood cells(Position... panels) {
        var occupied = Set.of(panels);
        return (x, y, z) -> {
            assertTrue(Math.abs(x) <= 2 && Math.abs(y) <= 2 && Math.abs(z) <= 2);
            return occupied.contains(new Position(x, y, z)) ? Cell.PANEL : Cell.AIR;
        };
    }

    private static Position pos(int x, int y) {
        return new Position(x, y, 0);
    }

    private record Position(int x, int y, int z) {}
}
