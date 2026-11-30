package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HullDismountTest {
    private static final BoundingBox HULL = new BoundingBox(-1, -1, -1, 1, 1, 1);

    @Test
    public void requiresFaceConnectedAir() {
        var start = BlockPos.ZERO;
        assertFalse(HullDismount.reachesExterior(HULL, start,
                pos -> !pos.equals(start) && !pos.equals(new BlockPos(1, 1, 0))));
        assertTrue(HullDismount.reachesExterior(HULL, start, pos -> pos.getY() != 0 || pos.getZ() != 0));
        assertFalse(HullDismount.reachesExterior(HULL, start, pos -> true));
    }

    @Test
    public void searchesAtMost512AirCells() {
        var start = new BlockPos(1, 0, 0);
        assertTrue(HullDismount.reachesExterior(new BoundingBox(0, -1, -1, 512, 1, 1), start,
                pos -> pos.getX() == 0 || pos.getY() != 0 || pos.getZ() != 0));
        assertFalse(HullDismount.reachesExterior(new BoundingBox(0, -1, -1, 513, 1, 1), start,
                pos -> pos.getX() == 0 || pos.getY() != 0 || pos.getZ() != 0));
    }

    @Test
    public void prefersTheClosestExitOnTheSeatLayer() {
        var nearest = new BlockPos(2, 0, 0);
        assertEquals(nearest, HullDismount.findExit(HULL, BlockPos.ZERO,
                pos -> pos.equals(nearest) || pos.equals(new BlockPos(-4, 0, 0)) || pos.equals(new BlockPos(0, 2, 0))));
    }

    @Test
    public void canExitAboveOrBelowTheHullWhenSidesAreBlocked() {
        var above = new BlockPos(0, 2, 0);
        var below = new BlockPos(0, -2, 0);
        assertEquals(above, HullDismount.findExit(HULL, BlockPos.ZERO, pos -> pos.equals(above) || pos.equals(below)));
        assertEquals(below, HullDismount.findExit(HULL, BlockPos.ZERO, below::equals));
    }

    @Test
    public void searchesUpToEightBlocksOutsideTheHull() {
        var lastExit = new BlockPos(9, 0, 0);
        assertEquals(lastExit, HullDismount.findExit(HULL, BlockPos.ZERO, lastExit::equals));
        assertNull(HullDismount.findExit(HULL, BlockPos.ZERO, new BlockPos(10, 0, 0)::equals));
    }
}
