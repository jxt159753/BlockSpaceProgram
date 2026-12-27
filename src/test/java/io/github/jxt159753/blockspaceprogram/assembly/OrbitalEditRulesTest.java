package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditRules.*;
import static io.github.jxt159753.blockspaceprogram.assembly.OrbitalEditRules.Failure.*;
import static org.junit.Assert.*;

import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class OrbitalEditRulesTest {
    private static final Cell ORIGIN = new Cell(0, 0, 0);
    private static final Cell ONE = new Cell(1, 0, 0);
    private static final Cell TWO = new Cell(2, 0, 0);

    @Test
    public void flightLimitsAreStrictAndReturnTheReasonEvenOnTheGround() {
        assertEquals(NONE, flight(true, false, 0.04, false, false, false));
        assertEquals(NONE, flight(false, true, 0, false, false, false));
        assertEquals(UNAVAILABLE, flight(false, false, 0, false, false, false));
        assertEquals(SPIN, flight(true, false, 0.05, false, false, false));
        assertEquals(SPIN, flight(true, false, Double.NaN, false, false, false));
        assertEquals(ENGINE, flight(false, false, 0, true, false, false));
        assertEquals(JOINT, flight(true, false, 0, false, true, false));
        assertEquals(CAPTURE, flight(true, false, 0, false, false, true));
        assertTrue(permitted(true, false, true));
        assertTrue(permitted(false, true, true));
        assertFalse(permitted(false, false, true));
        assertFalse(permitted(true, true, false));
    }

    @Test
    public void structuralMarkersTakePrecedenceOverOrdinaryBlockRestrictions() {
        assertEquals(SEGMENT, material(true, true, true));
        assertEquals(SEGMENT, material(true, false, false));
        assertEquals(BLOCK, material(false, false, true));
        assertEquals(BLOCK, material(false, true, false));
        assertEquals(NONE, material(false, true, true));
    }

    @Test
    public void reservationsCannotSpendTheSameItemTwice() {
        assertTrue(canReserve(1, 0, false));
        assertFalse(canReserve(1, 1, false));
        assertFalse(canReserve(1, 2, false));
        assertTrue(canReserve(1, 1, true));
        assertFalse(canReserve(0, 0, true));
    }

    @Test
    public void requireBoundedDeltaAndAnExactVersionAdvance() {
        assertTrue(validDelta(0, 1, 1));
        assertTrue(validDelta(9, 10, MAX_CHANGES));
        assertFalse(validDelta(9, 10, MAX_CHANGES + 1));
        assertFalse(validDelta(9, 10, 0));
        assertFalse(validDelta(9, 9, 1));
        assertFalse(validDelta(9, 11, 1));
        assertFalse(validDelta(-1, 0, 1));
        assertFalse(validDelta(Long.MAX_VALUE, Long.MIN_VALUE, 1));
    }

    @Test
    public void requireOneOwnerAcrossAllSixFacesIncludingParts() {
        var grid = Map.of(ORIGIN, 0, TWO, 1);
        assertEquals(SEGMENT, placement(ONE, 0, 1, 2, p -> grid.getOrDefault(p, -1), false));
        assertEquals(SEGMENT, placement(ONE, 0, 1, 2, p -> p.equals(TWO) ? -2 : p.equals(ORIGIN) ? 0 : -1, false));
        assertEquals(SEGMENT, placement(ONE, 0, 1, 2, p -> -1, false));
        assertEquals(SEGMENT, placement(ONE, 0, 1, 2, p -> p.equals(ORIGIN) ? 0 : -1, true));
        assertEquals(NONE, placement(ONE, 0, 1, 2, p -> p.equals(ORIGIN) ? 0 : -1, false));
        assertEquals(LIMIT, placement(ONE, 0, 2, 2, p -> -1, false));
        assertEquals(BLOCK, placement(ONE, 0, 1, 2, p -> 0, false));
    }

    @Test
    public void hollowShellAllowsInteriorAndExteriorButProtectsTheWall() {
        assertFalse(intersectsWall(0, 0, 2, 2));
        assertFalse(intersectsWall(2.5, 0, 2, 2));
        assertTrue(intersectsWall(2, 0, 2, 2));
        assertTrue(intersectsWall(-1.5, -1.5, 2, 2));
        assertTrue(intersectsWall(1, 0, 1.25, 1.9));
    }

    @Test
    public void removalMustPreserveConnectivity() {
        assertTrue(connected(Set.of(ORIGIN)));
        assertTrue(connected(Set.of(ORIGIN, ONE, TWO)));
        assertFalse(connected(Set.of()));
        assertFalse(connected(Set.of(ORIGIN, TWO)));
        assertFalse(connected(Set.of(ORIGIN, new Cell(1, 1, 0))));
    }

    @Test
    public void dockingAreaIncludesCenterAndEdgeButNotSidesOrRear() {
        assertTrue(ORIGIN.blocksPort(.5, 0, .5, 0, 1, 0, 3));
        assertTrue(ONE.blocksPort(.5, 0, .5, 0, 1, 0, 3));
        assertFalse(TWO.blocksPort(.5, 0, .5, 0, 1, 0, 3));
        assertFalse(ORIGIN.blocksPort(.5, 1, .5, 0, 1, 0, 3));
        assertTrue(ORIGIN.blocksPort(1, .5, .5, -1, 0, 0, 1));
    }

    @Test
    public void rejectWrappedCoordinatesAndBudgetOneLargeBatch() {
        assertTrue(new Cell(-2047, 2047, 0).inRange());
        assertFalse(new Cell(Integer.MIN_VALUE, 0, 0).inRange());
        assertFalse(new Cell(0, 2048, 0).inRange());
        assertTrue(canProcess(100_000_000L, 5, 0, true));
        assertFalse(canProcess(1, 5, 1, true));
        assertTrue(canProcess(4_999_999L, 5, 1, false));
        assertFalse(canProcess(5_000_000L, 5, 1, false));
    }
}
