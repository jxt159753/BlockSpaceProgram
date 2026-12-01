package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Transition;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SmoothTankLayoutTest {
    @Test
    public void straightColumnKeepsTwoRingsAndEachLayerColor() {
        var blocks = new HashMap<Cell, Integer>();
        for (int y = -3; y < 3; y++) {
            fill(blocks, -2, y, 10, 3, 3, y + 3);
        }
        var shells = SmoothTankLayout.find(blocks);
        assertEquals(1, shells.size());
        var shell = shells.getFirst();
        assertEquals(new SmoothTankLayout.Axis(-1, 23), shell.axis());
        assertEquals(List.of(0, 1, 2, 3, 4, 5), shell.layers().stream().map(SmoothTankLayout.Layer::color).toList());
        assertEquals(List.of(new Ring(0, 1.5), new Ring(6, 1.5)), shell.profile(Transition.TAPER).rings());
    }

    @Test
    public void comparesThreeProfilesInTheSameLocalCoordinates() {
        var blocks = new HashMap<Cell, Integer>();
        fill(blocks, 0, 0, 0, 5, 5, 0);
        fill(blocks, 0, 1, 0, 5, 5, 0);
        fill(blocks, 1, 2, 1, 3, 3, 1);
        fill(blocks, 1, 3, 1, 3, 3, 1);
        var shell = SmoothTankLayout.find(blocks).getFirst();
        assertEquals(List.of(new Ring(0, 2.5), new Ring(1, 2.5), new Ring(2, 1.5), new Ring(4, 1.5)),
                shell.profile(Transition.TAPER).rings());
        assertEquals(List.of(new Ring(0, 2.5), new Ring(2, 2.5), new Ring(2, 1.5), new Ring(4, 1.5)),
                shell.profile(Transition.STEP).rings());
        assertEquals(2.0, shell.profile(Transition.MIDPOINTS).radiusAt(2), 0);
    }

    @Test
    public void invalidLayerBreaksColumnWithoutHidingItsNeighbors() {
        var blocks = new HashMap<Cell, Integer>();
        fill(blocks, 0, 0, 0, 3, 3, 0);
        fill(blocks, 0, 1, 0, 3, 4, 0);
        fill(blocks, 0, 2, 0, 3, 3, 0);
        var shells = SmoothTankLayout.find(blocks);
        assertEquals(List.of(0, 2), shells.stream().map(SmoothTankLayout.Shell::baseY).toList());
        blocks.remove(new Cell(1, 0, 1));
        assertEquals(1, SmoothTankLayout.find(blocks).size());
    }

    @Test
    public void evenCentersJoinAndVerticallyTouchingOddCentersFallBack() {
        var blocks = new HashMap<Cell, Integer>();
        fill(blocks, 0, 0, 0, 4, 4, 0);
        fill(blocks, 1, 1, 1, 2, 2, 0);
        assertEquals(2, SmoothTankLayout.find(blocks).getFirst().layers().size());
        blocks.clear();
        fill(blocks, 0, 0, 0, 3, 3, 0);
        fill(blocks, 1, 1, 1, 2, 2, 0);
        assertTrue(SmoothTankLayout.find(blocks).isEmpty());
    }

    @Test
    public void aWideMiddleCellRetainsItsRadiusWhenTaperingAtBothEnds() {
        var blocks = new HashMap<Cell, Integer>();
        fill(blocks, 1, 0, 1, 1, 1, 0);
        fill(blocks, 0, 1, 0, 3, 3, 0);
        fill(blocks, 1, 2, 1, 1, 1, 0);
        var profile = SmoothTankLayout.find(blocks).getFirst().profile(Transition.TAPER);
        assertEquals(0.5, profile.radiusAt(1), 0);
        assertEquals(1.5, profile.radiusAt(1.5), 0);
        assertEquals(0.5, profile.radiusAt(2), 0);
    }

    private static void fill(Map<Cell, Integer> blocks, int x, int y, int z, int width, int length, int color) {
        for (int col = x; col < x + width; col++) {
            for (int row = z; row < z + length; row++) {
                blocks.put(new Cell(col, y, row), color);
            }
        }
    }
}
