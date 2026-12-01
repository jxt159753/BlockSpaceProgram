package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.*;

import java.util.List;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import org.junit.Test;

public class OrbitalMapViewportTest {
    @Test
    public void expandsSmallBodiesForBothRenderingAndPicking() {
        var globe = new OrbitalMapViewport.Sphere(OrbitVector.ZERO, 1);
        var view = OrbitalMapViewport.lookingAt(1402, 920, OrbitVector.ZERO, 500_000, 0, 0, List.of(globe), 12);
        var bounds = view.sphereBounds(view.spheres().getFirst());
        assertEquals(24, (bounds.right() - bounds.left()) * view.width() / 2, 1e-4);
        assertEquals(24, (bounds.top() - bounds.bottom()) * view.height() / 2, 1e-4);
        assertEquals(0, view.pickSphere(701 + 11.9, 460));
        assertEquals(-1, view.pickSphere(701 + 12.1, 460));
    }

    @Test
    public void pickingMapsAClippedSegmentBackToWorldTime() {
        var view = OrbitalMapViewport.lookingAt(1402, 920, new OrbitVector(0, 0, 0), 10, 0, 0, List.of());
        var start = new OrbitVector(9.5, 0, 0);
        var end = new OrbitVector(5, 1, 0);
        assertNull(view.project(start));
        var segment = view.project(start, end);
        assertNotNull(segment);
        assertEquals(view.near(), segment.a().z(), 1e-9);
        var midpoint = segment.at(0.5);
        var actual = view.project(start.lerp(end, segment.worldFraction(0.5)));
        assertEquals(midpoint.x(), actual.x(), 1e-9);
        assertEquals(midpoint.z(), actual.z(), 1e-9);
    }

    @Test
    public void pickingSeesFrontOrbitAndRejectsOrbitBehindTheGlobe() {
        var globe = new OrbitalMapViewport.Sphere(new OrbitVector(0, 0, 0), 2);
        var view = OrbitalMapViewport.lookingAt(1402, 920, new OrbitVector(0, 0, 0), 10, 0, 0, List.of(globe));
        assertEquals(0, view.pickSphere(view.width() / 2d, view.height() / 2d));
        assertFalse(view.hidden(view.project(new OrbitVector(4, 0, 0))));
        assertTrue(view.hidden(view.project(new OrbitVector(-4, 0, 0))));
        assertFalse(view.hidden(view.project(new OrbitVector(-4, 5, 0))));
    }
}
