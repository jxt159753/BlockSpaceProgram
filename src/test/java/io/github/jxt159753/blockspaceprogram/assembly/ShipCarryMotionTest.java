package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShipCarryMotionTest {
    private static final double STEP = 0.01;

    @Test
    public void followsAPointWithoutOvershootingTheSpeedOrAccelerationLimit() {
        var position = new Vector3d();
        var velocity = new Vector3d();
        var target = new Vector3d(10, 16, -4);
        for (int step = 0; step < 600; step++) {
            var error = target.sub(position, new Vector3d());
            var speed = ShipCarryMotion.follow(error, new Vector3d(), new Vector3d(), 5);
            var acceleration = ShipCarryMotion.acceleration(velocity, speed, 10, STEP);
            assertTrue(acceleration.length() <= 10 + 1e-9);
            velocity.fma(STEP, acceleration);
            assertTrue(velocity.length() <= 5 + 1e-9);
            position.fma(STEP, velocity);
        }
        assertTrue(position.distance(target) < 0.01);
    }

    @Test
    public void brakesBeforeLoweringAndSettlesAtTwoMetresPerSecond() {
        var velocity = new Vector3d(4, 0, 0);
        for (int step = 0; step < 200; step++) {
            var target = ShipCarryMotion.lower(velocity);
            assertTrue(target.length() <= 2);
            velocity.fma(STEP, ShipCarryMotion.acceleration(velocity, target, 10, STEP));
            assertTrue(velocity.y >= -2);
        }
        assertEquals(-2, velocity.y, 1e-4);
        assertEquals(0, velocity.x, 1e-4);
    }

    @Test
    public void rightsATippedShipAndKeepsItsInitialHeading() {
        double heading = 0.8;
        var orientation = new Quaterniond().rotationY(heading).rotateX(Math.PI / 2);
        assertEquals(heading, ShipCarryMotion.heading(orientation), 1e-9);
        var target = new Quaterniond().rotationY(heading);
        var spin = new Vector3d();
        for (int step = 0; step < 200; step++) {
            spin.fma(STEP, ShipCarryMotion.angularAcceleration(orientation, target, spin, STEP));
            orientation.premul(new Quaterniond().rotationXYZ(spin.x * STEP, spin.y * STEP, spin.z * STEP)).normalize();
        }
        assertTrue(orientation.transform(0, 1, 0, new Vector3d()).y > 0.999);
        assertEquals(heading, ShipCarryMotion.heading(orientation), 0.01);
    }
}
