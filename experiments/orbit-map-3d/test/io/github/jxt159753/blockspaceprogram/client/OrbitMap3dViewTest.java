package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.*;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class OrbitMap3dViewTest {
    @Test
    public void pickingMapsAClippedSegmentBackToWorldTime() {
        var view = OrbitMap3dView.lookingAt(1402, 920, Vec3.ZERO, 10, 0, 0, List.of());
        var start = new Vec3(9.5, 0, 0);
        var end = new Vec3(5, 1, 0);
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
        var globe = new OrbitMap3dView.Sphere(Vec3.ZERO, 2);
        var view = OrbitMap3dView.lookingAt(1402, 920, Vec3.ZERO, 10, 0, 0, List.of(globe));
        assertEquals(0, view.pickSphere(view.width() / 2d, view.height() / 2d));
        assertFalse(view.hidden(view.project(new Vec3(4, 0, 0))));
        assertTrue(view.hidden(view.project(new Vec3(-4, 0, 0))));
        assertFalse(view.hidden(view.project(new Vec3(-4, 5, 0))));
    }
}
