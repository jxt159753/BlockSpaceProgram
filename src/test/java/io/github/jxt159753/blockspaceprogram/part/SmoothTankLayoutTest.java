package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Axis;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Problem;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Tank;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SmoothTankLayoutTest {
    @Test
    public void bothEndsKeepTheirOwnClampsEvenWhenTheMarkerIsNotThePaintSource() {
        var blocks = new HashMap<Cell, Tank>();
        fill(blocks, 0, 0, 0, 3, 3, 0);
        fill(blocks, 0, 1, 0, 3, 3, 0);
        blocks.put(new Cell(1, 0, 1), new Tank(3, true, true, false));
        blocks.put(new Cell(2, 1, 1), new Tank(4, true, false, true));
        var shell = SmoothTankLayout.find(blocks).shells().getFirst();
        assertTrue(shell.layers().getFirst().bottomClamp());
        assertFalse(shell.layers().getFirst().topClamp());
        assertFalse(shell.layers().getLast().bottomClamp());
        assertTrue(shell.layers().getLast().topClamp());
        assertEquals(0, shell.layers().getLast().color());
        assertEquals(List.of(), shell.seams());
    }

    @Test
    public void sixLayersShareTwoRingsAndOnlyTwoColorSeams() {
        var blocks = new HashMap<Cell, Tank>();
        for (int y = -3; y < 3; y++) {
            fill(blocks, -2, y, 10, 3, 3, (y + 3) / 2);
            blocks.put(new Cell(-1, y, 10), new Tank(4, true));
        }
        var result = SmoothTankLayout.find(blocks);
        assertTrue(result.problems().isEmpty());
        assertEquals(1, result.shells().size());
        var shell = result.shells().getFirst();
        assertEquals(new Axis(-1, 23), shell.axis());
        assertEquals(List.of(0, 0, 1, 1, 2, 2), shell.layers().stream().map(SmoothTankLayout.Layer::color).toList());
        assertEquals(List.of(new Ring(0, 1.5), new Ring(6, 1.5)), shell.profile().rings());
        assertEquals(List.of(2.0, 4.0), shell.seams());
    }

    @Test
    public void oddWidthsTaperInsideTheWideLayer() {
        var blocks = new HashMap<Cell, Tank>();
        for (int height = 0; height < 6; height++) {
            int inset = height / 2;
            int width = 5 - 2 * inset;
            fill(blocks, inset, height, inset, width, width, 0);
        }
        var shell = SmoothTankLayout.find(blocks).shells().getFirst();
        assertEquals(List.of(new Ring(0, 2.5), new Ring(1, 2.5), new Ring(2, 1.5), new Ring(3, 1.5),
                new Ring(4, 0.5), new Ring(6, 0.5)), shell.profile().rings());
        assertEquals(2, shell.profile().radiusAt(1.5), 0);
        assertEquals(List.of(1.0, 2.0, 3.0, 4.0), shell.seams());
    }

    @Test
    public void hollowFairingLayersUseTheirOutlineAndTaperInsideTheWideLayer() {
        var blocks = new HashMap<Cell, Tank>();
        fill(blocks, 0, 0, 0, 5, 5, 0);
        blocks.keySet().removeIf(cell -> cell.x() > 0 && cell.x() < 4 && cell.z() > 0 && cell.z() < 4);
        fill(blocks, 0, 1, 0, 5, 5, 0);
        fill(blocks, 1, 2, 1, 3, 3, 2);
        blocks.put(new Cell(0, 0, 0), new Tank(3, true));
        var fairing = SmoothTankLayout.findFairing(blocks).shells().getFirst();
        assertEquals(List.of(true, false, false), fairing.layers().stream().map(SmoothTankLayout.Layer::hollow).toList());
        assertEquals(List.of(3, 0, 2), fairing.layers().stream().map(SmoothTankLayout.Layer::color).toList());
        assertEquals(List.of(new Ring(0, 2.5), new Ring(1, 2.5), new Ring(2, 1.5), new Ring(3, 1.5)),
                fairing.profile().rings());
        assertEquals(Problem.NOT_SQUARE, SmoothTankLayout.find(blocks).problems().get(new Cell(0, 0, 0)));

        blocks.remove(new Cell(0, 0, 2));
        assertEquals(Problem.NOT_SQUARE, SmoothTankLayout.findFairing(blocks).problems().get(new Cell(0, 0, 0)));
    }

    @Test
    public void concentricOutlinesOnlyJoinWhenTheirPanelsTouchVertically() {
        var blocks = new HashMap<Cell, Tank>();
        fill(blocks, 0, 0, 0, 5, 5, 0);
        fill(blocks, 1, 1, 1, 3, 3, 0);
        blocks.keySet().removeIf(cell -> cell.y() == 0 && cell.x() > 0 && cell.x() < 4 && cell.z() > 0 && cell.z() < 4);
        assertEquals(List.of(0, 1), SmoothTankLayout.findFairing(blocks).shells().stream().map(Shell::baseY).toList());
    }

    @Test
    public void evenWidthsShareAnAxisButTouchingOddAndEvenWidthsDoNot() {
        var blocks = new HashMap<Cell, Tank>();
        fill(blocks, 0, 0, 0, 4, 4, 0);
        fill(blocks, 0, 1, 0, 4, 4, 0);
        fill(blocks, 1, 2, 1, 2, 2, 0);
        fill(blocks, 1, 3, 1, 2, 2, 0);
        var shell = SmoothTankLayout.find(blocks).shells().getFirst();
        assertEquals(new Axis(4, 4), shell.axis());
        assertEquals(List.of(new Ring(0, 2), new Ring(1, 2), new Ring(2, 1), new Ring(4, 1)), shell.profile().rings());

        blocks.clear();
        fill(blocks, 0, 0, 0, 3, 3, 0);
        fill(blocks, 1, 1, 1, 2, 2, 0);
        var result = SmoothTankLayout.find(blocks);
        assertTrue(result.shells().isEmpty());
        assertEquals(Problem.OFF_AXIS_ABOVE, result.problems().get(new Cell(0, 0, 0)));
        assertEquals(Problem.OFF_AXIS_BELOW, result.problems().get(new Cell(2, 1, 2)));
    }

    @Test
    public void invalidLayerBreaksTheColumnAndHorizontalTanksStayRounded() {
        var blocks = new HashMap<Cell, Tank>();
        for (int y = 0; y < 6; y++) {
            fill(blocks, 0, y, 0, 3, y == 3 ? 4 : 3, 0);
        }
        var horizontal = new Cell(3, 3, 2);
        blocks.put(horizontal, new Tank(0, false));
        var result = SmoothTankLayout.find(blocks);
        assertEquals(List.of(0, 4), result.shells().stream().map(Shell::baseY).toList());
        assertEquals(List.of(2, 2), result.shells().stream().map(shell -> shell.profile().rings().size()).toList());
        assertEquals(Problem.NOT_SQUARE, result.problems().get(new Cell(1, 3, 1)));
        assertEquals(Problem.HORIZONTAL, result.problems().get(horizontal));

        var missing = new Cell(1, 0, 1);
        blocks.remove(missing);
        assertEquals(Problem.NOT_SQUARE, SmoothTankLayout.find(blocks).problems().get(new Cell(0, 0, 0)));
    }

    @Test
    public void tapersOnBothSidesOfOneLayerMeetAtItsMiddle() {
        var blocks = new HashMap<Cell, Tank>();
        fill(blocks, 1, 0, 1, 1, 1, 0);
        fill(blocks, 0, 1, 0, 3, 3, 0);
        fill(blocks, 1, 2, 1, 1, 1, 0);
        var shell = SmoothTankLayout.find(blocks).shells().getFirst();
        assertEquals(0.5, shell.profile().radiusAt(1), 0);
        assertEquals(1.5, shell.profile().radiusAt(1.5), 0);
        assertEquals(0.5, shell.profile().radiusAt(2), 0);
        assertEquals(List.of(1.0, 1.5, 2.0), shell.seams());
    }

    @Test
    public void profilesBeyondSixteenRingsSplitAtMatchingLayerEnds() {
        var blocks = new HashMap<Cell, Tank>();
        for (int y = 0; y < 32; y++) {
            int inset = y % 2;
            int size = 5 - inset * 2;
            fill(blocks, inset, y, inset, size, size, inset);
        }
        var shells = SmoothTankLayout.find(blocks).shells();
        assertTrue(shells.size() > 1);
        assertEquals(32, shells.stream().mapToInt(shell -> shell.layers().size()).sum());
        assertTrue(shells.stream().allMatch(shell -> shell.profile().rings().size() <= RevolvedProfile.MAX_RINGS));
        assertTrue(shells.getFirst().bottomEnd());
        assertTrue(shells.getLast().topEnd());
        for (int i = 1; i < shells.size(); i++) {
            var lower = shells.get(i - 1);
            var upper = shells.get(i);
            assertFalse(lower.topEnd());
            assertFalse(upper.bottomEnd());
            assertEquals(lower.baseY() + lower.layers().size(), upper.baseY());
            assertEquals(lower.profile().rings().getLast().radius(), upper.profile().rings().getFirst().radius(), 0);
            assertTrue(lower.seams().contains(lower.profile().height()));
            assertTrue(upper.seams().contains(0.0));
        }
    }

    private static void fill(Map<Cell, Tank> blocks, int minX, int y, int minZ, int width, int length, int color) {
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + length; z++) {
                blocks.put(new Cell(x, y, z), new Tank(color, true));
            }
        }
    }
}
