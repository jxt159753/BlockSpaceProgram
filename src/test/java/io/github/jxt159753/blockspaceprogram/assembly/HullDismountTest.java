package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HullDismountTest {
    private static final BoundingBox HULL = new BoundingBox(-1, -1, -1, 1, 1, 1);

    @Test
    public void keepsTheJumpApexInAnOffsetCabinButRejectsTheHullAndExterior() {
        var bounds = HullDismount.blockBounds(new AABB(-2, 4, -2, 3, 10, 3).move(20481032, 128, 20481032));
        var inside = new BoundingBox(20481031, 133, 20481031, 20481033, 136, 20481033);
        var apex = new BlockPos(20481032, 134, 20481032);
        assertTrue(HullDismount.isCabinAir(bounds, apex, pos -> !inside.isInside(pos)));
        assertFalse(HullDismount.isCabinAir(bounds, apex.above(3), pos -> !inside.isInside(pos)));
        assertFalse(HullDismount.isCabinAir(bounds, apex.above(4), pos -> !inside.isInside(pos)));
        var door = apex.east(2);
        assertFalse(HullDismount.isCabinAir(bounds, apex, pos -> !inside.isInside(pos) && !pos.equals(door)));
    }

    @Test
    public void aTallStructureBesideAnOpenDeckDoesNotMakeItACabin() {
        var bounds = new BoundingBox(-50, 0, -50, 50, 50, 50);
        assertFalse(HullDismount.isCabinAir(bounds, new BlockPos(0, 2, 0),
                pos -> pos.getY() == 0 || pos.getX() == 50));
    }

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
    public void prefersTheCabinFloorOverTheSeatEvenWhenSealed() {
        var bounds = new BoundingBox(-2, -1, -2, 2, 3, 2);
        var interior = new BoundingBox(-1, 0, -1, 1, 2, 1);
        var seat = BlockPos.ZERO;
        Predicate<BlockPos> occupied = pos -> seat.equals(pos) || !interior.isInside(pos);
        assertFalse(HullDismount.reachesExterior(bounds, seat.above(), occupied));
        assertEquals(seat.east(), HullDismount.findCabinSpot(bounds, seat, occupied,
                pos -> pos.equals(seat.east()) || pos.equals(seat.above())));
    }

    @Test
    public void skipsLowCeilingsHolesAndBlockedStandingBoxes() {
        var bounds = new BoundingBox(-2, -1, -2, 2, 2, 2);
        var seat = BlockPos.ZERO;
        var floor = seat.below();
        var blocks = Set.of(seat, seat.above(2), floor.north(), seat.north().above(),
                floor.south(), floor.east());
        assertEquals(seat.east(), HullDismount.findCabinSpot(bounds, seat, blocks::contains,
                pos -> !pos.equals(seat.south())));
        assertNull(HullDismount.findCabinSpot(bounds, seat, blocks::contains,
                pos -> pos.equals(seat.north()) || pos.equals(seat.west())));
    }

    @Test
    public void needsTwoFreeCellsAboveTheSeatIfAllSidesAreBlocked() {
        var seat = BlockPos.ZERO;
        var bounds = new BoundingBox(-1, -1, -1, 1, 3, 1);
        assertEquals(seat.above(), HullDismount.findCabinSpot(bounds, seat,
                pos -> !pos.equals(seat.above()) && !pos.equals(seat.above(2)), pos -> true));
        assertNull(HullDismount.findCabinSpot(HULL, seat, pos -> !pos.equals(seat.above()), pos -> true));
        assertNull(HullDismount.findCabinSpot(HULL, seat, pos -> true, pos -> true));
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
