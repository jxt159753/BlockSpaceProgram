package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.Box;
import io.github.jxt159753.blockspaceprogram.client.ReentryProjection.DirectionBin;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ReentryProjectionTest {
    private static final double EPSILON = 1e-8;
    private static final Box ROCKET = new Box(0, 0, 0, 3, 12, 3);

    @Test
    public void noseFirstShowsOnlyTheThreeByThreeCap() {
        var surface = ReentryProjection.project(List.of(ROCKET), DirectionBin.of(new Vector3d(0, 1, 0)));
        assertEquals(12 * 12, surface.cells().size());
        assertEquals(3, surface.size(), EPSILON);
        assertEquals(12, surface.hit(5, -7).depth(), EPSILON);
        assertPoint(surface.stagnation(), 1.5, 12, 1.5);
        assertNull(surface.hit(12, -7));
    }

    @Test
    public void broadsideShowsTheWholeSideAndItsFourWakeEdges() {
        var surface = ReentryProjection.project(List.of(ROCKET), DirectionBin.of(new Vector3d(1, 0, 0)));
        assertEquals(12 * 48, surface.cells().size());
        assertEquals(12, surface.size(), EPSILON);
        assertEquals(3, surface.hit(11, -48).depth(), EPSILON);
        assertPoint(surface.stagnation(), 3, 6, 1.5);

        var mesh = ReentryFlameMesh.build(surface);
        assertEquals(List.of(9.0, 9.0, 144.0, 144.0),
                mesh.wake().stream().map(ReentryFlameMesh.Ribbon::lengthSquared).sorted().toList());
        for (var quad : mesh.shock()) {
            for (var vertex : List.of(quad.a(), quad.b(), quad.c(), quad.d())) {
                assertTrue(vertex.point().x() >= 3.1 - EPSILON);
                assertTrue(vertex.point().x() <= 3.3 + EPSILON);
            }
        }
    }

    @Test
    public void diagonalFlowFindsBothFacesAndTheLeadingEdge() {
        var surface = ReentryProjection.project(List.of(ROCKET), DirectionBin.of(new Vector3d(1, 1, 0)));
        assertEquals(12 * 42, surface.cells().size());
        assertEquals(15 / Math.sqrt(2), surface.size(), EPSILON);
        assertEquals(1, surface.hit(5, -34).axis());
        assertEquals(12 * Math.sqrt(2) - 8.375, surface.hit(5, -34).depth(), EPSILON);
        assertEquals(0, surface.hit(5, 0).axis());
        assertEquals(3 * Math.sqrt(2) - 0.125, surface.hit(5, 0).depth(), EPSILON);
        assertPoint(surface.stagnation(), 3, 12, 1.5);
        assertNull(surface.hit(5, 8));
    }

    @Test
    public void projectionKeepsGapsAndTakesTheFirstHit() {
        var surface = ReentryProjection.project(List.of(
                new Box(0, 0, 0, 1, 1, 1), new Box(0, 2, 0, 1, 3, 1), new Box(2, 0, 0, 3, 1, 1)),
                DirectionBin.of(new Vector3d(0, 1, 0)));
        assertEquals(32, surface.cells().size());
        assertEquals(3, surface.hit(1, -1).depth(), EPSILON);
        assertEquals(1, surface.hit(9, -1).depth(), EPSILON);
        assertNull(surface.hit(5, -1));
        assertPoint(surface.stagnation(), 1, 3, 0.5);
    }

    @Test
    public void bothMeshesFitTheVertexBudgetDuringBlending() {
        var fragments = new ArrayList<Box>();
        for (int x = 0; x < 24; x++) {
            for (int z = 0; z < 24; z++) {
                fragments.add(new Box(x * 2, 0, z * 2, x * 2 + 1, 1, z * 2 + 1));
            }
        }
        int vertices = vertexCount(fragments, new Vector3d(0, 1, 0)) + vertexCount(fragments, new Vector3d(0, 1, 0.1));
        assertTrue(vertices > 0);
        assertTrue(vertices <= 4_000);
    }

    private static int vertexCount(List<Box> boxes, Vector3dc wind) {
        var mesh = ReentryFlameMesh.build(ReentryProjection.project(boxes, DirectionBin.of(wind)));
        return 4 * mesh.shock().size() + 8 * ReentryFlameMesh.WAKE_SECTIONS * mesh.wake().size();
    }

    private static void assertPoint(Vector3dc point, double x, double y, double z) {
        assertEquals(x, point.x(), EPSILON);
        assertEquals(y, point.y(), EPSILON);
        assertEquals(z, point.z(), EPSILON);
    }
}
