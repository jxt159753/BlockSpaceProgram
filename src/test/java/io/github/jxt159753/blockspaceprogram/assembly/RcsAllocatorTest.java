package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RcsAllocatorTest {
    private static final Vector3dc ZERO = new Vector3d();
    private static final double EPSILON = 0.25;

    @Test
    public void signedActuatorsAndWheelMeetFeasibleRequestsAndClipDiagonals() {
        var center = new Vector3d(2, 8, -4);
        var outlet = new Vector3d(2, 0, -4);
        double lateral = 360_000 * Math.sin(Math.toRadians(5));
        var gimbal = RcsAllocator.Actuator.gimbal(4, outlet, new Vector3d(0, 1, 0), lateral);
        var unit = new Vector3d(3, 0, -4).normalize();
        for (var actuators : List.of(List.of(gimbal), List.<RcsAllocator.Actuator>of())) {
            for (double wheel : new double[]{0, 500}) {
                double available = wheel + (actuators.isEmpty() ? 0 : 8 * lateral);
                for (double fraction : new double[]{0, 0.5, 1, 3}) {
                    var target = unit.mul(fraction * available, new Vector3d());
                    var result = RcsAllocator.allocate(List.of(), ZERO, target, wheel, actuators, center);
                    assertTrue(result.wheelTorque().length() <= wheel + 1e-8);
                    assertTrue(result.force().length() <= (actuators.isEmpty() ? 0 : lateral) + 1e-8);
                    assertEquals(0, result.force().y(), 0);
                    assertEquals(0, outlet.sub(center, new Vector3d()).cross(result.force())
                            .add(result.wheelTorque()).distance(result.torque()), 1e-7);
                    if (fraction <= 1) {
                        assertEquals(0, target.distance(result.torque()), Math.max(1e-8, target.length() * 0.0099));
                    } else {
                        // Clipping a square solution to a disk can change the direction when saturated.
                        assertEquals(wheel, result.wheelTorque().length(), 1e-6);
                        assertEquals(actuators.isEmpty() ? 0 : lateral, result.force().length(), 1e-6);
                        assertTrue(result.torque().length() <= available + 1e-6);
                    }
                }
            }
        }
    }

    @Test
    public void gimbalTorqueUsesCurrentCenterAndDoesNotProvideTranslation() {
        var axis = new Vector3d(0, 1, 0);
        var outlet = new Vector3d(0, -8, 0);
        var unit = new Vector3d(1, 0, 0);
        var mount = RcsAllocator.Actuator.gimbal(0, outlet, axis, 100);
        assertEquals(800, mount.torque(ZERO).along(unit), 1e-8);
        assertEquals(400, mount.torque(new Vector3d(0, -4, 0)).along(unit), 1e-8);
        assertEquals(0, mount.torque(ZERO).along(axis), 0);
        assertEquals(800, mount.torque(ZERO).along(new Vector3d(1, 1e-6, 0).normalize()), 1e-6);
        var move = RcsAllocator.allocate(List.of(), unit, ZERO, 0, List.of(mount), ZERO);
        assertTrue(move.deflections().isEmpty());
        assertEquals(0, move.force().length(), 0);
        var off = RcsAllocator.Actuator.gimbal(0, outlet, axis, 0);
        var noThrust = RcsAllocator.allocate(List.of(), ZERO, unit, 0, List.of(off), ZERO);
        assertEquals(0, noThrust.force().length(), 0);
        assertEquals(0, noThrust.torque().length(), 0);
    }

    @Test
    public void lateralControlCanCoexistWithRcsTranslation() {
        var centered = jet(0, 0, 0, 0, 350, 0);
        var gimbal = RcsAllocator.Actuator.gimbal(0, new Vector3d(0, -8, 0), new Vector3d(0, 1, 0), 31_000);
        var target = new Vector3d(100_000, 0, 0);
        var result = RcsAllocator.allocate(List.of(centered), new Vector3d(0, 350, 0), target, 500, List.of(gimbal), ZERO);
        assertEquals(350, result.force().y(), EPSILON);
        assertEquals(0, result.torque().distance(target), target.length() * 0.0099);
        assertTrue(result.deflections().getFirst().force().length() <= 31_000);
        assertBounded(result);
    }

    @Test
    public void symmetricTranslationHasNoMoment() {
        var jets = new ArrayList<RcsAllocator.Jet>();
        for (int x : new int[]{-1, 1}) {
            for (int y : new int[]{-1, 1}) {
                for (int direction : new int[]{-1, 1}) {
                    jets.add(jet(x, y, 0, 0, 0, direction * 250));
                }
            }
        }
        var result = RcsAllocator.allocate(jets, new Vector3d(0, 0, 700), ZERO, 0);
        assertEquals(700, result.force().z(), EPSILON);
        assertEquals(0, result.torque().length(), 1e-4);
        assertEquals(0.70, result.fuelFlow(), 0.001);
        assertBounded(result);
    }

    @Test
    public void wheelCancelsOffsetThrustOrSolverReturnsMinimumError() {
        var jets = List.of(jet(0, 1, 0, 1_000, 0, 0));
        var force = new Vector3d(1_000, 0, 0);
        var withWheel = RcsAllocator.allocate(jets, force, ZERO, 1_500);
        assertEquals(1_000, withWheel.force().x(), EPSILON);
        assertEquals(0, withWheel.torque().length(), 1e-4);
        assertEquals(1_000, withWheel.wheelTorque().z(), EPSILON);
        var withoutWheel = RcsAllocator.allocate(jets, force, ZERO, 0);
        assertEquals(200, withoutWheel.force().x(), EPSILON);
        assertEquals(-200, withoutWheel.torque().z(), EPSILON);
        assertEquals(0, RcsAllocator.pureThrust(jets, new Vector3d(1, 0, 0), 0), 0);
    }

    @Test
    public void coplanarJetsCanRotateWithoutTranslating() {
        var jets = List.of(jet(0, 1, 0, 1_000, 0, 0), jet(0, -1, 0, -800, 0, 0));
        var torque = new Vector3d(0, 0, -1_000);
        var result = RcsAllocator.allocate(jets, ZERO, torque, 0);
        assertEquals(0, result.force().length(), EPSILON);
        assertEquals(-1_000, result.torque().z(), EPSILON);
        assertBounded(result);
    }

    @Test
    public void pureTorqueIsIndependentOfCenterOfMass() {
        var torque = new Vector3d(1_400, 2_800, 1_400);
        for (var center : List.of(ZERO, new Vector3d(0, 0.1, 0), new Vector3d(0.1, 0.1, 0.1))) {
            var jets = new ArrayList<RcsAllocator.Jet>();
            for (int side : new int[]{-1, 1}) {
                jets.addAll(quad(new Vector3d(2 * side, 0, 0).sub(center), 1, 2));
                jets.addAll(quad(new Vector3d(0, 0, 2 * side).sub(center), 0, 1));
            }
            for (int axis = 0; axis < 3; axis++) {
                var direction = new Vector3d().setComponent(axis, 1);
                assertEquals(torque.get(axis), RcsAllocator.pureTorque(jets, direction), 1);
                assertEquals(torque.get(axis), RcsAllocator.pureTorque(jets, direction.negate()), 1);
            }
        }
    }

    @Test
    public void pureTorqueRejectsForceAndCrossAxisTorque() {
        var singleQuad = quad(new Vector3d(1.9, -0.1, -0.1), 1, 2);
        var parallelJets = List.of(jet(0, 1, 0, 350, 0, 0), jet(0, -1, 0, 350, 0, 0));
        var diagonalCouple = List.of(jet(0, 1, 1, 1_000, 0, 0), jet(0, -1, -1, -1_000, 0, 0));
        for (int axis = 0; axis < 3; axis++) {
            for (int sense : new int[]{-1, 1}) {
                var direction = new Vector3d().setComponent(axis, sense);
                assertEquals(0, RcsAllocator.pureTorque(singleQuad, direction), 0);
                assertEquals(0, RcsAllocator.pureTorque(parallelJets, direction), 0);
                assertEquals(0, RcsAllocator.pureTorque(diagonalCouple, direction), 0);
            }
        }
    }

    @Test
    public void translationAndCombinedAllocationUseTheCurrentArms() {
        var jets = List.of(jet(-1.25, 0, 0, 0, 350, 0), jet(0.75, 0, 0, 0, 350, 0));
        var force = new Vector3d(0, 400, 0);
        var translation = RcsAllocator.allocate(jets, force, ZERO, 0);
        assertEquals(0, translation.force().distance(force), EPSILON);
        assertEquals(0, translation.torque().length(), EPSILON);
        assertEquals(150.0 / 350, translation.openings()[0], 1e-3);

        var torque = new Vector3d(0, 0, 100);
        var combined = RcsAllocator.allocate(jets, force, torque, 0);
        assertEquals(0, combined.force().distance(force), EPSILON);
        assertEquals(0, combined.torque().distance(torque), EPSILON);
        assertEquals(100.0 / 350, combined.openings()[0], 1e-3);
    }

    @Test
    public void collinearJetsDoNotFireForUnreachableAxes() {
        var jets = List.of(jet(-1, 0, 0, 800, 0, 0), jet(1, 0, 0, -800, 0, 0));
        var result = RcsAllocator.allocate(jets, new Vector3d(0, 700, 0), new Vector3d(0, 0, 300), 0);
        assertEquals(0, result.force().length(), 0);
        assertEquals(0, result.torque().length(), 0);
        assertEquals(0, result.fuelFlow(), 0);
    }

    @Test
    public void saturatedSingleAxisAndDiagonalRetainDirection() {
        var jets = List.of(jet(0, 0, 0, 800, 0, 0), jet(0, 0, 0, 0, 300, 0));
        var diagonal = RcsAllocator.allocate(jets, new Vector3d(2_000, 2_000, 0), ZERO, 0);
        assertEquals(300, diagonal.force().x(), EPSILON);
        assertEquals(diagonal.force().x(), diagonal.force().y(), 1e-3);
        assertEquals(0, diagonal.force().z(), 0);
        var axial = RcsAllocator.allocate(jets, new Vector3d(2_000, 0, 0), ZERO, 0);
        assertEquals(800, axial.force().x(), EPSILON);
        assertEquals(0, axial.force().y(), 1e-3);
        assertBounded(diagonal);
        assertBounded(axial);
    }

    @Test
    public void wheelAloneAvoidsFuelUse() {
        var jets = List.of(jet(0, 1, 0, 1_000, 0, 0), jet(0, -1, 0, -800, 0, 0));
        var result = RcsAllocator.allocate(jets, ZERO, new Vector3d(0, 0, -700), 1_500);
        assertEquals(0, result.fuelFlow(), 0);
        assertEquals(-700, result.wheelTorque().z(), 0);
    }

    @Test
    public void unreachableDiagonalUsesLeastSquaresAcrossAvailableAxes() {
        var jets = List.of(jet(0, 0, 0, 800, 0, 0), jet(0, 0, 0, 0, 0, 300));
        var result = RcsAllocator.allocate(jets, new Vector3d(2_000, 2_000, 200), ZERO, 0);
        assertEquals(800, result.force().x(), EPSILON);
        assertEquals(0, result.force().y(), 0);
        assertEquals(200, result.force().z(), EPSILON);
        var direction = new Vector3d(1, 1, 0).normalize();
        assertEquals(0, RcsAllocator.pureThrust(jets, direction, 0), 0);
        assertEquals(400 / Math.sqrt(2), RcsAllocator.translationThrust(jets, direction, 0, false), EPSILON);
    }

    @Test
    public void nearAxialRcsCorrectionRetainsAuthority() {
        var jets = new ArrayList<RcsAllocator.Jet>();
        for (int side : new int[]{-1, 1}) {
            jets.addAll(quad(new Vector3d(2 * side, 0.02, 0), 1, 2));
            jets.addAll(quad(new Vector3d(0, 0.02, 2 * side), 0, 1));
        }
        var direction = new Vector3d(0.00024, 1, 0.00001).normalize();
        assertEquals(1_400 / direction.y, RcsAllocator.pureThrust(jets, direction, 4_000), EPSILON);
    }

    @Test
    public void wheelLimitCanReducePureThrust() {
        var jets = List.of(jet(0, 1, 0, 1_000, 0, 0));
        var direction = new Vector3d(1, 0, 0);
        var result = RcsAllocator.allocate(jets, new Vector3d(2_000, 0, 0), ZERO, 300);
        assertEquals(300, result.force().x(), EPSILON);
        assertEquals(0, result.torque().length(), 1e-3);
        assertEquals(result.force().x(), RcsAllocator.pureThrust(jets, direction, 300), 1e-6);
    }

    private static RcsAllocator.Jet jet(double x, double y, double z, double fx, double fy, double fz) {
        var force = new Vector3d(fx, fy, fz);
        double thrust = force.length();
        return new RcsAllocator.Jet(new Vector3d(x, y, z), force.div(thrust), thrust, thrust / 1_000);
    }

    private static List<RcsAllocator.Jet> quad(Vector3dc arm, int firstAxis, int secondAxis) {
        // The outlet offsets along each thrust axis do not contribute to its moment.
        return List.of(new RcsAllocator.Jet(arm, new Vector3d().setComponent(firstAxis, 1), 350, 0.16),
                new RcsAllocator.Jet(arm, new Vector3d().setComponent(firstAxis, -1), 350, 0.16),
                new RcsAllocator.Jet(arm, new Vector3d().setComponent(secondAxis, 1), 350, 0.16),
                new RcsAllocator.Jet(arm, new Vector3d().setComponent(secondAxis, -1), 350, 0.16));
    }

    private static void assertBounded(RcsAllocator.Result result) {
        for (double opening : result.openings()) {
            assertTrue(opening >= 0 && opening <= 1);
        }
    }
}
