package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.junit.Test;

public class ShipOrbitCameraTest {
    @Test
    public void pitchCrossesBothPolesAndReturnsToTheStartingView() {
        var identity = new Quaterniond();
        for (boolean locked : new boolean[] {true, false}) {
            var camera = new ShipOrbitCamera(locked, identity, identity);
            float yaw = 180;
            for (int step = 1; step <= 24; step++) {
                var previous = camera.rotation(identity);
                camera.turn(0, -100);
                var current = camera.rotation(identity);
                assertEquals(Math.toRadians(15), HandoffMotion.angle(previous, current), 1e-10);
                var forward = current.transform(new Vector3d(0, 0, -1));
                if (step % 6 == 0) {
                    assertEquals(Math.sin(step * Math.PI / 12), forward.y, 1e-10);
                    assertEquals(-Math.cos(step * Math.PI / 12), forward.z, 1e-10);
                }

                var angles = HandoffCameraAngles.resolve(new Quaternionf(current), new Quaternionf(), false, yaw);
                yaw = angles.yaw();
                var rendered = new Quaterniond().rotationYXZ(Math.toRadians(180 - yaw),
                        Math.toRadians(-angles.pitch()), Math.toRadians(-angles.roll()));
                assertEquals(1, Math.abs(current.dot(rendered)), 1e-10);
            }
            assertSameRotation(identity, camera.rotation(identity));
        }
    }

    @Test
    public void yawOrbitsAroundTheCamerasUpAfterPitching() {
        var identity = new Quaterniond();
        var camera = new ShipOrbitCamera(false, identity, identity);
        camera.turn(0, -600);
        var start = camera.rotation(identity);
        var up = start.transform(new Vector3d(0, 1, 0));
        var forward = start.transform(new Vector3d(0, 0, -1));

        camera.turn(600, 0);
        var turned = camera.rotation(identity);
        assertEquals(0, up.distance(turned.transform(new Vector3d(0, 1, 0))), 1e-10);
        var expectedForward = new Quaterniond().rotationAxis(-Math.PI / 2, up.x, up.y, up.z).transform(forward);
        assertEquals(0, expectedForward.distance(turned.transform(new Vector3d(0, 0, -1))), 1e-10);

        camera.turn(1800, 0);
        assertSameRotation(start, camera.rotation(identity));
    }

    @Test
    public void startingViewSurvivesFrameSwitchAndOnlyLockedViewInheritsShipRotation() {
        var ship = new Quaterniond().rotationXYZ(1.2, 0.4, -0.6);
        var view = new Quaterniond().rotationXYZ(-1.4, 0.7, 2.0);
        var roll = new Quaterniond().rotationZ(0.9);
        var rolledShip = new Quaterniond(roll).mul(ship);

        var locked = new ShipOrbitCamera(true, view, ship);
        assertSameRotation(view, locked.rotation(ship));
        var rollingView = locked.rotation(rolledShip);
        assertSameRotation(new Quaterniond(roll).mul(view), rollingView);

        var unlocked = new ShipOrbitCamera(false, rollingView, rolledShip);
        assertSameRotation(rollingView, unlocked.rotation(rolledShip));
        assertSameRotation(rollingView, unlocked.rotation(ship));
    }

    private static void assertSameRotation(Quaterniondc expected, Quaterniondc actual) {
        assertEquals(1, Math.abs(expected.dot(actual)), 1e-10);
    }
}
