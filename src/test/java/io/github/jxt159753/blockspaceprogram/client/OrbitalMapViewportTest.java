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

    @Test
    public void panningKeepsTheGrabbedPointUnderTheCursor() {
        var focus = new OrbitVector(3_000_000, -1_000_000, 600_000);
        var offset = new OrbitVector(-1_254, 2_602, 86);
        var before = OrbitalMapViewport.lookingAt(1460, 872, focus.add(offset), 83_000, 0.7, -0.5, List.of());
        var anchor = offset.add(before.offsetOnCenterPlane(532, 703));
        var grabbed = before.project(focus.add(anchor));
        assertEquals(532, grabbed.x(), 1e-8);
        assertEquals(703, grabbed.y(), 1e-8);

        var movedFocus = focus.add(new OrbitVector(100, -200, 300));
        var pan = new OrbitalMapViewport.Pan(anchor, 870, 216);
        var after = OrbitalMapViewport.lookingAt(1460, 872, movedFocus, 95_000, 0.7, -0.5, List.of(), 0, pan, 1_000_000);
        var dragged = after.project(movedFocus.add(anchor));
        assertEquals(870, dragged.x(), 1e-8);
        assertEquals(216, dragged.y(), 1e-8);
        assertEquals(95_000, dragged.z(), 1e-8);
    }

    @Test
    public void panningKeepsTheGrabbedPointWhenAvoidingABody() {
        var pan = new OrbitalMapViewport.Pan(OrbitVector.ZERO, 900, 720);
        var clearView = OrbitalMapViewport.lookingAt(1000, 1000, OrbitVector.ZERO, 20, 0, 0, List.of(), 0, pan, 100);
        var body = new OrbitalMapViewport.Sphere(clearView.eye(), 3);
        var obstructed = OrbitalMapViewport.lookingAt(1000, 1000, OrbitVector.ZERO, 20, 0, 0, List.of(body), 0, pan, 100);
        var dragged = obstructed.project(OrbitVector.ZERO);
        assertEquals(7, obstructed.eye().subtract(body.center()).length(), 1e-9);
        assertEquals(900, dragged.x(), 1e-9);
        assertEquals(720, dragged.y(), 1e-9);
    }

    @Test
    public void panningLimitsOffsetByLength() {
        var focus = new OrbitVector(10, -20, 30);
        var pan = new OrbitalMapViewport.Pan(OrbitVector.ZERO, 940, 680);
        var unrestricted = OrbitalMapViewport.lookingAt(1000, 1000, focus, 200, 0.5, 0.7, List.of(), 0, pan, 1_000);
        var limited = OrbitalMapViewport.lookingAt(1000, 1000, focus, 200, 0.5, 0.7, List.of(), 0, pan, 30);
        var direction = unrestricted.center().subtract(focus).normalize();
        var offset = limited.center().subtract(focus);
        assertEquals(30, offset.length(), 1e-9);
        assertEquals(30, offset.dot(direction), 1e-9);
    }

    @Test
    public void easesTowardTheNewCenterAndFreezesWhenTheTargetDisappears() {
        var offset = new OrbitVector(10, 20, 0);
        var target = new OrbitVector(110, 20, 0);
        var centered = OrbitalMapViewport.moveOffset(offset, target, 1000);
        assertEquals(new OrbitVector(34, 20, 0), centered);
        assertEquals(centered, OrbitalMapViewport.moveOffset(centered, null, 1000));
        assertEquals(20, OrbitalMapViewport.moveOffset(centered, null, 20).length(), 1e-9);
        assertEquals(24, OrbitalMapViewport.moveOffset(OrbitVector.ZERO, target, 100).length(), 1e-9);
    }

    @Test
    public void pannedCenterMovesWithTheFocusAndRemainsCenteredAfterRotationAndZoom() {
        var offset = new OrbitVector(-1_600, 1_250, 125);
        var focus = new OrbitVector(1_500_000, 70_000, 250);
        var view = OrbitalMapViewport.lookingAt(1280, 720, focus.add(offset), 20_000, 0, 0, List.of());
        var movement = new OrbitVector(4_000, -500, 100);
        var nextCenter = focus.add(movement).add(OrbitalMapViewport.moveOffset(offset, null, 50_000));
        var nextView = OrbitalMapViewport.lookingAt(1280, 720, nextCenter, 10_000, 1.75, -0.7, List.of());
        assertEquals(movement, nextView.center().subtract(view.center()));
        var projected = nextView.project(nextCenter);
        assertEquals(640, projected.x(), 1e-9);
        assertEquals(360, projected.y(), 1e-9);
        assertEquals(10_000, projected.z(), 1e-9);
    }
}
