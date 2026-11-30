package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.GroundContact.Box;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.*;

public class GroundContactTest {
    private static final List<Box> SHIP = List.of(new Box(0, 0, 0, 1, 1, 1),
            new Box(1, 1, 0, 2, 2, 1), new Box(0, 2, 0, 1, 3, 1));

    @Test
    public void uprightUsesTheFootprintIncludingAnOverhangingEdge() {
        var origin = new Vector3d(10, 2, 20);
        var rotation = new Quaterniond();
        assertTrue(on(SHIP, origin, rotation, new Box(10.9, 0, 20.25, 11.5, 2, 20.75)));
        assertFalse(on(SHIP, origin, rotation, new Box(11, 0, 20, 12, 2, 21)));
        assertFalse(on(SHIP, origin, rotation, new Box(10, 2.1, 20, 11, 3, 21)));
    }

    @Test
    public void sidewaysUsesTheOuterSideCell() {
        var origin = new Vector3d(10, 4, 20);
        var rotation = new Quaterniond().rotateZ(-Math.PI / 2);
        assertTrue(on(SHIP, origin, rotation, new Box(11, 1, 20, 12, 2, 21)));
        assertFalse(on(SHIP, origin, rotation, new Box(10, 1, 20, 11, 2, 21)));
    }

    @Test
    public void invertedUsesTheRoof() {
        assertTrue(on(SHIP, new Vector3d(10, 5, 20), new Quaterniond().rotateZ(Math.PI),
                new Box(9, 1, 20, 10, 2, 21)));
    }

    @Test
    public void measuresFromTheActualQuarterCellToTheTerrainShape() {
        var cell = List.of(new Box(0.25, 0.75, 0.25, 0.5, 1, 0.5));
        var slab = new Box(0, 0, 0, 1, 0.5, 1);
        assertTrue(on(cell, new Vector3d(), new Quaterniond(), slab));
        assertFalse(on(cell, new Vector3d(0, 0.01, 0), new Quaterniond(), slab));
        assertFalse(on(cell, new Vector3d(0, 2, 0), new Quaterniond(), slab));
    }

    @Test
    public void aRockingFootStillHasSupportWhenItPenetratesTheGrass() {
        var cell = List.of(new Box(0, 0, 0, 1, 1, 1));
        var rotation = new Quaterniond().rotateZ(Math.toRadians(-0.7));
        assertTrue(on(cell, new Vector3d(0, 0.986, 0), rotation, new Box(0, 0, 0, 1, 1, 1)));
    }

    @Test
    public void onlyTheLowestLayerQueriesTerrain() {
        var root = new Box(0, 0, 0, 1, 1, 1);
        var upper = new Box(1, 0.25, 0, 1.25, 0.5, 0.25);
        int[] queries = {0};
        assertFalse(GroundContact.supported(List.of(upper, root), new Vector3d(), new Quaterniond(), feet -> {
            queries[0]++;
            return List.of();
        }));
        assertEquals(1, queries[0]);
    }

    @Test
    public void emptyCornerOfARotatedCellCannotSupportIt() {
        var cell = List.of(new Box(-0.5, 0, -0.5, 0.5, 1, 0.5));
        var rotation = new Quaterniond().rotateY(Math.PI / 4);
        assertFalse(on(cell, new Vector3d(), rotation, new Box(0.55, -1, 0.55, 1, 0, 1)));
        assertTrue(on(cell, new Vector3d(), rotation, new Box(0.55, -1, -0.05, 1, 0, 0.05)));
    }

    private static boolean on(List<Box> cells, Vector3d origin, Quaterniond rotation, Box ground) {
        return GroundContact.supported(cells, origin, rotation, feet -> List.of(ground));
    }
}
