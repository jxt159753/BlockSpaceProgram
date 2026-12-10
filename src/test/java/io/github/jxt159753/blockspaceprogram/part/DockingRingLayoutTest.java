package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.DockingRingLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.DockingRingLayout.Face;
import io.github.jxt159753.blockspaceprogram.part.DockingRingLayout.Port;
import io.github.jxt159753.blockspaceprogram.part.DockingRingLayout.Problem;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class DockingRingLayoutTest {
    @Test
    public void fitsSolidAndHollowRingsOnEveryFace() {
        for (var face : Face.values()) {
            for (int size = 1; size <= 5; size++) {
                assertFits(face, size, false);
                if (size >= 3) {
                    assertFits(face, size, true);
                }
            }
        }
    }

    @Test
    public void rejectsRectanglesAndAdjacentRingsAsOneGroup() {
        var rectangle = square(Face.SOUTH, 3, false);
        rectangle.keySet().removeIf(cell -> cell.x() == 0);
        assertRejected(rectangle, Problem.NOT_SQUARE);

        var touching = square(Face.SOUTH, 4, true);
        square(Face.SOUTH, 4, true).forEach((cell, face) -> touching.put(new Cell(cell.x() + 4, cell.y(), cell.z()), face));
        assertRejected(touching, Problem.NOT_SQUARE);
    }

    @Test
    public void rejectsOversizedRingsAndHolesOutsideTheCenter() {
        assertRejected(square(Face.SOUTH, 6, false), Problem.SIZE);

        var offsetHole = square(Face.SOUTH, 3, false);
        offsetHole.remove(new Cell(0, 1, -3));
        assertRejected(offsetHole, Problem.PATTERN);

        var partialHole = square(Face.SOUTH, 4, true);
        partialHole.put(new Cell(1, 1, -3), Face.SOUTH);
        assertRejected(partialHole, Problem.PATTERN);

        var differentCenter = square(Face.SOUTH, 3, true);
        differentCenter.put(new Cell(1, 1, -3), Face.NORTH);
        var result = DockingRingLayout.find(differentCenter, differentCenter::containsKey);
        assertEquals(Problem.PATTERN, result.rejected().getFirst().problem());
        assertEquals(1, result.ports().size());
    }

    @Test
    public void keepsDifferentPlanesFacingsAndDiagonalContactsSeparate() {
        var markers = Map.of(new Cell(0, 0, 0), Face.SOUTH, new Cell(1, 1, 0), Face.SOUTH,
                new Cell(0, 0, -1), Face.NORTH, new Cell(0, 1, 0), Face.UP, new Cell(1, 1, 2), Face.SOUTH);
        var result = DockingRingLayout.find(markers, markers::containsKey);
        assertEquals(5, result.ports().size());
        assertTrue(result.rejected().isEmpty());
        assertTrue(result.ports().stream().allMatch(port -> port.size() == 1));
    }

    @Test
    public void checksTheWholeFrontLayerIncludingTheHollowCenter() {
        var markers = square(Face.SOUTH, 4, true);
        for (var cell : Set.of(new Cell(0, 0, -2), new Cell(1, 1, -2))) {
            var result = DockingRingLayout.find(markers, pos -> markers.containsKey(pos) || pos.equals(cell));
            assertEquals(Problem.BLOCKED, result.rejected().getFirst().problem());
            assertTrue(result.ports().isEmpty());
        }
        var clear = DockingRingLayout.find(markers, pos -> markers.containsKey(pos) || pos.equals(new Cell(1, 1, -4)));
        assertTrue(clear.rejected().isEmpty());
        assertEquals(1, clear.ports().size());
    }

    private static void assertFits(Face face, int size, boolean hollow) {
        var markers = square(face, size, hollow);
        var result = DockingRingLayout.find(markers, markers::containsKey);
        double center = size / 2.0;
        var expected = switch (face) {
            case DOWN -> new Port(center, -3, center, face, size, hollow);
            case UP -> new Port(center, -2, center, face, size, hollow);
            case NORTH -> new Port(center, center, -3, face, size, hollow);
            case SOUTH -> new Port(center, center, -2, face, size, hollow);
            case WEST -> new Port(-3, center, center, face, size, hollow);
            case EAST -> new Port(-2, center, center, face, size, hollow);
        };
        assertTrue(result.rejected().isEmpty());
        assertEquals(expected, result.ports().getFirst());
        assertEquals(1, result.ports().size());
    }

    private static void assertRejected(Map<Cell, Face> markers, Problem problem) {
        var result = DockingRingLayout.find(markers, markers::containsKey);
        assertTrue(result.ports().isEmpty());
        assertEquals(1, result.rejected().size());
        var rejected = result.rejected().getFirst();
        assertEquals(problem, rejected.problem());
        assertEquals(markers.keySet(), Set.copyOf(rejected.cells()));
    }

    private static Map<Cell, Face> square(Face face, int size, boolean hollow) {
        var markers = new HashMap<Cell, Face>();
        for (int u = 0; u < size; u++) {
            for (int v = 0; v < size; v++) {
                if (!hollow || u == 0 || v == 0 || u == size - 1 || v == size - 1) {
                    var cell = switch (face) {
                        case DOWN, UP -> new Cell(u, -3, v);
                        case NORTH, SOUTH -> new Cell(u, v, -3);
                        case WEST, EAST -> new Cell(-3, u, v);
                    };
                    markers.put(cell, face);
                }
            }
        }
        return markers;
    }
}
