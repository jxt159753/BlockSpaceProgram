package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.GroundContact.Box;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.*;

public class ShipImpactTest {
    private static final Vector3d ZERO = new Vector3d();
    private static final Vector3d UP = new Vector3d(0, 1, 0);
    private static final Box CELL = new Box(0, 0, 0, 1, 1, 1);
    private static final Box FLOOR = new Box(0, -1, 0, 1, 0, 1);

    @Test
    public void projectionUsesOnlyTheComponentTowardTheSurface() {
        assertEquals(10, ShipImpact.closingSpeed(new Vector3d(12, -10, 0), ZERO, ZERO, ZERO, UP), 1e-9);
        assertEquals(0, ShipImpact.closingSpeed(new Vector3d(12, 0, 0), ZERO, ZERO, ZERO, UP), 1e-9);
        assertEquals(-3, ShipImpact.closingSpeed(new Vector3d(12, 3, 0), ZERO, ZERO, ZERO, UP), 1e-9);
        assertEquals(8, ShipImpact.closingSpeed(new Vector3d(8, -2, 0), ZERO, ZERO, ZERO, new Vector3d(-1, 0, 0)), 1e-9);
    }

    @Test
    public void spinChangesTheNormalSpeedOnOppositeSidesOfTheCenterOfMass() {
        var center = new Vector3d(11, 3, 7);
        var linear = new Vector3d(0, -5, 0);
        var angular = new Vector3d(0, 0, 3);
        assertEquals(11, ShipImpact.closingSpeed(linear, angular, center, new Vector3d(9, 1, 7), UP), 1e-9);
        assertEquals(-1, ShipImpact.closingSpeed(linear, angular, center, new Vector3d(13, 1, 7), UP), 1e-9);
    }

    @Test
    public void damageRequiresStrictlyExceedingTheBlockResistance() {
        assertEquals(0, ShipImpact.excess(4, 6), 1e-9);
        assertEquals(0, ShipImpact.excess(6, 6), 1e-9);
        assertEquals(2, ShipImpact.excess(10, 8), 1e-9);
        assertEquals(0, ShipImpact.excess(10, 14), 1e-9);
    }

    @Test
    public void groundSpreadStartsAboveTenMetresPerSecondOfExcessAndIsBounded() {
        assertEquals(0, ShipImpact.groundImpactRadius(ShipImpact.excess(3, 4), 0.1, 12), 0);
        assertEquals(0, ShipImpact.groundImpactRadius(ShipImpact.excess(14, 4), 0.1, 12), 0);
        assertEquals(1.2, ShipImpact.groundImpactRadius(ShipImpact.excess(20, 4), 0.1, 12), 1e-9);
        assertEquals(5.2, ShipImpact.groundImpactRadius(ShipImpact.excess(40, 4), 0.1, 12), 1e-9);
        assertEquals(12, ShipImpact.groundImpactRadius(396, 0.1, 12), 0);
        assertEquals(0, ShipImpact.groundImpactRadius(36, 0, 12), 0);
        assertEquals(0, ShipImpact.groundImpactRadius(36, 0.1, 0), 0);
    }

    @Test
    public void spreadUsesDistanceToTheCellNotItsCenterOrAnEnclosingCube() {
        var point = new Vector3d(0.5, 0, 0.5);
        assertFalse(ShipImpact.withinRadius(CELL, point, 0));
        assertTrue(ShipImpact.withinRadius(new Box(2, 0, 0, 3, 1, 1), point, 1.5));
        assertFalse(ShipImpact.withinRadius(new Box(2, 0, 2, 3, 1, 3), point, 1.5));
    }

    @Test
    public void excessSpeedDeterminesWhichBlocksBehindTheContactAreReached() {
        var point = new Vector3d(0.5, 0, 0.5);
        var lower = new Box(0, 0, 0, 1, 3, 1);
        var upper = new Box(0, 3, 0, 1, 6, 1);
        double depth20 = ShipImpact.penetrationDepth(ShipImpact.excess(20, 4), 0.1);
        double depth40 = ShipImpact.penetrationDepth(ShipImpact.excess(40, 4), 0.1);
        assertEquals(1.6, depth20, 1e-9);
        assertEquals(3.6, depth40, 1e-9);
        assertTrue(new ShipImpact.Penetration(point, UP, depth20).reaches(lower));
        assertFalse(new ShipImpact.Penetration(point, UP, depth20).reaches(upper));
        assertTrue(new ShipImpact.Penetration(point, UP, depth40).reaches(upper));
        assertTrue(new ShipImpact.Penetration(point, UP, 3).reaches(upper));
        assertFalse(new ShipImpact.Penetration(point, UP, 3 - 1e-4).reaches(upper));
    }

    @Test
    public void penetrationOnlyReachesOccupiedGeometryOnTheInwardSegment() {
        var point = new Vector3d(0, 0.5, 0.5);
        var east = new Vector3d(1, 0, 0);
        var penetration = new ShipImpact.Penetration(point, east, 3);
        assertTrue(penetration.reaches(new Box(2, 0.25, 0.25, 2.75, 0.75, 0.75)));
        assertFalse(penetration.reaches(new Box(1, 0.75, 0.25, 2, 1, 0.75)));
        assertFalse(penetration.reaches(new Box(-1, 0, 0, 0, 1, 1)));
        assertFalse(penetration.reaches(new Box(4, 0, 0, 5, 1, 1)));
        var diagonal = new Vector3d(1, 1, 0).normalize();
        assertTrue(new ShipImpact.Penetration(point, diagonal, 3).reaches(new Box(1, 1, 0, 2, 2, 1)));
        assertFalse(new ShipImpact.Penetration(point, east, ShipImpact.penetrationDepth(36, 0)).reaches(CELL));
        assertFalse(new ShipImpact.Penetration(point, east, ShipImpact.penetrationDepth(0, 1)).reaches(CELL));
    }

    @Test
    public void floorAndWallContactsGivePointsOnTheirNearestFace() {
        var probe = new ShipImpact.Probe(new Vector3d(0, 0.25, 0), new Quaterniond());
        probe.select(CELL);
        var floorContact = probe.nearestFace(FLOOR, List.of(FLOOR));
        assertNotNull(floorContact);
        assertEquals(new Vector3d(0.5, 0, 0.5), floorContact.point());
        assertEquals(UP, floorContact.normal());

        var wall = new Box(1.1, 0, 0, 2.1, 1, 1);
        var wallContact = probe.nearestFace(wall, List.of(wall));
        assertNotNull(wallContact);
        assertEquals(new Vector3d(-1, -0.0, -0.0), wallContact.normal());
        assertEquals(1.1, wallContact.point().x(), 1e-9);

        var tooLow = new Box(0, -2, 0, 1, -0.01, 1);
        assertNull(probe.nearestFace(tooLow, List.of(tooLow)));
    }

    @Test
    public void aSeamInFlatGroundCannotTurnAHorizontalSlideIntoAnImpact() {
        var adjacentFloor = new Box(-1, -1, 0, 0, 0, 1);
        var probe = new ShipImpact.Probe(new Vector3d(0.1, -0.01, 0), new Quaterniond());
        probe.select(CELL);
        assertEquals(UP, probe.nearestFace(FLOOR, List.of(FLOOR, adjacentFloor)).normal());
        assertNull(probe.nearestFace(adjacentFloor, List.of(FLOOR, adjacentFloor)));

        var step = new Box(-1, 0, 0, 0, 1, 1);
        var contact = probe.nearestFace(step, List.of(FLOOR, step));
        assertNotNull(contact);
        assertEquals(1, contact.normal().x(), 1e-9);
    }

    @Test
    public void theEmptyCornerOfARotatedCellDoesNotTouchASmallObstacle() {
        var probe = new ShipImpact.Probe(new Vector3d(), new Quaterniond().rotateY(Math.PI / 4));
        probe.select(new Box(-0.5, 0, -0.5, 0.5, 1, 0.5));
        var obstacle = new Box(0.62, -1, 0.62, 1, 0, 1);
        assertNull(probe.nearestFace(obstacle, List.of(obstacle)));
    }

    @Test
    public void sweepFindsAThinFloorEvenWhenBothEndPosesAreClear() {
        var sweep = new ShipImpact.Sweep(new Vector3d(0, 2, 0), new Quaterniond(), new Vector3d(0, -10, 0));
        var slab = new Box(0, -0.5, 0, 1, 0, 1);
        assertTrue(sweep.select(CELL).intersects(slab));
        var hit = sweep.hit(slab, 1);
        assertNotNull(hit);
        assertEquals(0.2, hit.time(), 1e-9);
        assertEquals(0, hit.contact().point().y(), 1e-9);
        assertEquals(1, hit.contact().normal().y(), 1e-9);
        assertNull(sweep.hit(slab, 0.19));
    }

    @Test
    public void sweepPreservesTangentialMotionAcrossFlatTerrain() {
        var sweep = new ShipImpact.Sweep(new Vector3d(0, -0.002, 0), new Quaterniond(), new Vector3d(4, 0, 0));
        var nextFloor = new Box(1, -1, 0, 2, 0, 1);
        sweep.select(CELL);
        assertNull(sweep.hit(nextFloor, 1));
        var step = new Box(2, 0, 0, 3, 0.5, 1);
        var hit = sweep.hit(step, 1);
        assertNotNull(hit);
        assertEquals(0.25, hit.time(), 1e-9);
        assertEquals(-1, hit.contact().normal().x(), 1e-9);
    }

    @Test
    public void sweepRejectsTerrainInTheEmptyCornerOfARotatedCollisionBox() {
        var sweep = new ShipImpact.Sweep(new Vector3d(0, 2, 0), new Quaterniond().rotateY(Math.PI / 4),
                new Vector3d(0, -4, 0));
        var obstacle = new Box(0.62, -1, 0.62, 1, 0, 1);
        assertTrue(sweep.select(new Box(-0.5, 0, -0.5, 0.5, 1, 0.5)).intersects(obstacle));
        assertNull(sweep.hit(obstacle, 1));
        assertNotNull(sweep.hit(new Box(0.3, -1, 0.3, 1, 0, 1), 1));
    }

    @Test
    public void aSlightStartingOverlapOnlyStopsMotionIntoTheSurface() {
        var start = new Vector3d(0, -0.002, 0);
        var down = new ShipImpact.Sweep(start, new Quaterniond(), new Vector3d(0, -1, 0));
        down.select(CELL);
        var hit = down.hit(FLOOR, 1);
        assertNotNull(hit);
        assertEquals(0, hit.time(), 1e-9);
        assertEquals(0.002, hit.initialOverlap(), 1e-9);
        var up = new ShipImpact.Sweep(start, new Quaterniond(), new Vector3d(0, 1, 0));
        up.select(CELL);
        assertNull(up.hit(FLOOR, 1));
    }
}
