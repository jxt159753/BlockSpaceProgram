package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

public class FairingSeparationTest {
    private static final double EPSILON = 1.0e-10;

    @Test
    public void symmetricLobesMoveOppositeWaysAndOpenAtTheTop() {
        var axis = new Vector3d(0, 1, 0);
        var radials = FairingSeparation.radials(axis, List.of(body(0, 2, 3, 680), body(0, 2, -3, 680)));
        assertVector(new Vector3d(0, 0, 1), radials.getFirst());
        assertVector(new Vector3d(0, 0, -1), radials.getLast());
        assertVector(new Vector3d(0.5, 0, 0), FairingSeparation.spin(axis, radials.getFirst(), 2, 2));
        assertVector(new Vector3d(-0.5, 0, 0), FairingSeparation.spin(axis, radials.getLast(), 2, 2));
    }

    @Test
    public void centersOnTheCombinedAxisHaveNoRadialDirection() {
        var lobes = FairingSeparation.radials(new Vector3d(0, 1, 0), List.of(body(2, 1, 0, 10), body(2, 3, 0, 30)));
        for (var lobe : lobes) {
            assertVector(new Vector3d(), lobe);
        }
    }

    private static FairingSeparation.Body body(double x, double y, double z, double mass) {
        return new FairingSeparation.Body(new Vector3d(x, y, z), mass);
    }

    private static void assertVector(Vector3dc expected, Vector3dc actual) {
        assertEquals(expected.x(), actual.x(), EPSILON);
        assertEquals(expected.y(), actual.y(), EPSILON);
        assertEquals(expected.z(), actual.z(), EPSILON);
    }
}
