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
        var lobes = FairingSeparation.radials(axis, List.of(body(0, 2, 3, 680), body(0, 2, -3, 680)));
        var kicks = FairingSeparation.kicks(lobes, 3000, 2);
        assertVector(new Vector3d(0, 0, 1360), kicks.getFirst().impulse());
        assertVector(new Vector3d(0, 0, -1360), kicks.getLast().impulse());
        assertVector(new Vector3d(0.5, 0, 0), kicks.getFirst().spin());
        assertVector(new Vector3d(-0.5, 0, 0), kicks.getLast().spin());
    }

    @Test
    public void asymmetricLobesEachGainTwoMetersPerSecondRelativeToRecoilingSupport() {
        var axis = new Vector3d(-1, 0, 0);
        var lobes = FairingSeparation.radials(axis, List.of(body(-0.1, 3, 0, 100), body(-3, -1, -3, 400),
                body(-2, -1, 4, 250)));
        double supportMass = 760;
        var kicks = FairingSeparation.kicks(lobes, supportMass, 2);
        var supportVelocity = new Vector3d();
        kicks.forEach(kick -> supportVelocity.sub(kick.impulse()));
        supportVelocity.div(supportMass);
        for (int i = 0; i < lobes.size(); i++) {
            var lobe = lobes.get(i);
            var kick = kicks.get(i);
            var velocity = kick.impulse().div(lobe.mass(), new Vector3d());
            assertEquals(2, velocity.sub(supportVelocity, new Vector3d()).dot(lobe.radial()), EPSILON);
            assertEquals(0, velocity.dot(axis), EPSILON);
            var spinTowardsRadial = kick.spin().cross(axis, new Vector3d()).dot(lobe.radial());
            assertEquals(velocity.dot(lobe.radial()) / (2 * lobe.height()), spinTowardsRadial, EPSILON);
        }
        assertEquals(0.5, lobes.getFirst().height(), EPSILON);
    }

    @Test
    public void centersOnTheCombinedAxisNeedTheStandardSeparationPath() {
        var lobes = FairingSeparation.radials(new Vector3d(0, 1, 0), List.of(body(2, 1, 0, 10), body(2, 3, 0, 30)));
        for (var lobe : lobes) {
            assertVector(new Vector3d(), lobe.radial());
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
