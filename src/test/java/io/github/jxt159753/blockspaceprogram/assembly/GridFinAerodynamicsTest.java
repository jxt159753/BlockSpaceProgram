package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GridFinAerodynamicsTest {
    private static final double EPS = 1e-9;
    private static final Vector3d OUT = new Vector3d(1, 0, 0);
    private static final Vector3d STILL = new Vector3d();

    @Test
    public void massCompensationIsBoundedAndCanBeDisabled() {
        assertEquals(1, GridFinAerodynamics.controlMultiplier(2_721, 4_000, 4), 0);
        assertEquals(1, GridFinAerodynamics.controlMultiplier(4_000, 4_000, 4), 0);
        assertEquals(3, GridFinAerodynamics.controlMultiplier(12_000, 4_000, 4), 0);
        assertEquals(4, GridFinAerodynamics.controlMultiplier(40_000, 4_000, 4), 0);
        assertEquals(1, GridFinAerodynamics.controlMultiplier(40_000, 4_000, 1), 0);
    }

    @Test
    public void noAdditionalForcesWhenFoldedInVacuumOrAtRest() {
        var airspeed = new Vector3d(3, -4, 0);
        for (var loads : List.of(
                GridFinAerodynamics.loads(OUT, STILL, airspeed, STILL, 2, 2, 1.5, 0.6, 0),
                GridFinAerodynamics.loads(OUT, STILL, airspeed, STILL, 0, 2, 1.5, 0.6, 1),
                GridFinAerodynamics.loads(OUT, STILL, STILL, STILL, 2, 2, 1.5, 0.6, 1))) {
            assertEquals(0, loads.drag().lengthSquared(), 0);
            assertEquals(0, loads.control().lengthSquared(), 0);
        }
    }

    @Test
    public void controlDirectionAndLimitIncludeTheSineOfTheAngleToTheNormal() {
        var velocity = new Vector3d(3, -4, 0);
        var loads = GridFinAerodynamics.loads(OUT, STILL, velocity, STILL, 2, 2, 1.5, 0.6, 0.5);
        // q = 25 Pa, area times progress = 1 m², |n cross vHat| = 0.8.
        assertEquals(37.5, loads.drag().length(), EPS);
        assertEquals(-187.5, loads.drag().dot(velocity), EPS);
        assertEquals(0, loads.control().dot(velocity), EPS);
        assertEquals(0, loads.control().dot(OUT), EPS);
        assertEquals(-12, loads.control().z(), EPS);
        var axial = GridFinAerodynamics.loads(OUT, STILL, OUT, STILL, 2, 2, 1.5, 0.6, 1);
        assertEquals(0, axial.control().lengthSquared(), 0);
        assertEquals(3, axial.drag().length(), EPS);
    }

    @Test
    public void rotatingFinUsesItsOwnAirspeedAtTheCenterOfTheGrille() {
        var loads = GridFinAerodynamics.loads(OUT, new Vector3d(2, 0, 0), STILL, new Vector3d(0, 0, -5),
                1, 1, 1.5, 0.6, 1);
        assertEquals(75, loads.drag().y(), EPS);
        assertEquals(-30, loads.control().z(), EPS);
    }

    @Test
    public void strictSustainedThresholdsAndImmediateLandingRetraction() {
        var automatic = new GridFinDeployment(false);
        automatic.step(false, -500, false, 10);
        automatic.step(true, -2.1, false, 0.8);
        automatic.step(true, -2, false, 0.5);
        for (int tick = 0; tick < 19; tick++) automatic.step(true, -3, false, 0.05);
        assertFalse(automatic.deployed());
        automatic.step(true, -3, false, 0.05);
        assertTrue(automatic.deployed());
        automatic.step(true, 9, false, 0.9);
        automatic.step(true, 2, false, 2);
        automatic.step(true, 9, false, 0.5);
        assertTrue(automatic.deployed());
        automatic.step(true, 9, false, 0.5);
        assertFalse(automatic.deployed());
        automatic.step(true, -3, false, 1);
        automatic.step(true, -3, true, 0.01);
        assertFalse(automatic.deployed());
    }

    @Test
    public void hingeSwingsFromUprightToHorizontalAndReversesSmoothly() {
        var hinge = new Vector3d(0, 2, 0);
        var axis = new Vector3d(0, 0, -1);
        double phase = GridFinDeployment.advance(0, true, 0.375, 1.5);
        assertEquals(0.15625, GridFinDeployment.progress(phase), EPS);
        assertEquals(Math.PI / 4, GridFinDeployment.angle(GridFinDeployment.progress(0.5)), EPS);
        assertEquals(0, GridFinDeployment.advance(phase, false, 0.375, 1.5), EPS);
        assertEquals(1, GridFinDeployment.advance(phase, true, 1.125, 1.5), EPS);
        var stowed = GridFinAerodynamics.center(hinge, OUT, axis, 0);
        var open = GridFinAerodynamics.center(hinge, OUT, axis, 1);
        assertEquals(0, stowed.distance(0.075, 2.5, 0), EPS);
        assertEquals(0, open.distance(0.5, 1.925, 0), EPS);
    }

    @Test
    public void signedActuatorSuppliesBothTorqueDirectionsButNoTranslationCommand() {
        var arm = new Vector3d(0, 5, 0);
        var loads = GridFinAerodynamics.loads(OUT, arm, new Vector3d(0, -10, 0), STILL, 1, 1, 1.5, 0.6, 1);
        var column = RcsAllocator.Actuator.single(9, arm, loads.control());
        for (double sign : new double[]{-1, 1}) {
            var result = RcsAllocator.allocate(List.of(), STILL, new Vector3d(sign * 300, 0, 0), 0, List.of(column), STILL);
            assertEquals(1, result.deflections().size());
            var force = result.deflections().getFirst().force();
            assertEquals(sign * 30, force.z(), 0.01);
            assertEquals(150 * sign, arm.cross(force, new Vector3d()).x(), 0.05);
            assertEquals(9, result.deflections().getFirst().part());
        }
        assertTrue(RcsAllocator.allocate(List.of(), OUT, STILL, 0, List.of(column), STILL).deflections().isEmpty());
    }
}
