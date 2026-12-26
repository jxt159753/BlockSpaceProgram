package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
    public void yawUsesTheReferenceUpAndAddsNoRollAfterPitching() {
        var ship = new Quaterniond().rotationXYZ(1.2, 0.4, -0.6);
        for (boolean locked : new boolean[] {true, false}) {
            var frame = locked ? ship : new Quaterniond();
            var camera = new ShipOrbitCamera(locked, frame, ship);
            camera.turn(0, -300);
            camera.turn(600, 0);
            var yawed = new Quaterniond(frame).rotateY(-Math.PI / 2);
            assertSameRotation(new Quaterniond(yawed).rotateX(Math.PI / 4), camera.rotation(ship));

            camera.turn(0, 300);
            assertSameRotation(yawed, camera.rotation(ship));
            camera.turn(1800, 0);
            assertSameRotation(frame, camera.rotation(ship));
        }
    }

    @Test
    public void horizontalInputFollowsTheScreenThroughRepeatedFlips() {
        var ship = new Quaterniond().rotationZ(Math.PI);
        for (boolean locked : new boolean[] {true, false}) {
            var frame = locked ? ship : new Quaterniond();
            var up = frame.transformPositiveY(new Vector3d());
            for (int pitch : new int[] {-80, 80}) {
                var camera = new ShipOrbitCamera(locked, frame, ship);
                // 12 degrees per step crosses each pole mid-drag, twice in each direction.
                for (int step = 0; step < 60; step++) {
                    var right = camera.rotation(ship).transformPositiveX(new Vector3d());
                    int yaw = step % 2 == 0 ? 20 : -20;
                    camera.turn(yaw, pitch);
                    var view = camera.rotation(ship);
                    var forward = view.transform(new Vector3d(0, 0, -1));
                    assertTrue(yaw * forward.dot(right) > 0);
                    assertEquals(0, view.transformPositiveX(new Vector3d()).dot(up), 1e-10);
                }
            }
        }
    }

    @Test
    public void atThePoleYawKeepsTheViewVerticalAndUsesTheApproachDirection() {
        var identity = new Quaterniond();
        for (int approach : new int[] {-1, 1}) {
            var start = new Quaterniond().rotateX(Math.toRadians(90 - approach * 15));
            var camera = new ShipOrbitCamera(false, start, identity);
            camera.turn(0, -approach * 100);
            for (int step = 1; step <= 4; step++) {
                camera.turn(600, 0);
                var expected = new Quaterniond().rotationY(-approach * step * Math.PI / 2).rotateX(Math.PI / 2);
                assertSameRotation(expected, camera.rotation(identity));
            }
        }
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
