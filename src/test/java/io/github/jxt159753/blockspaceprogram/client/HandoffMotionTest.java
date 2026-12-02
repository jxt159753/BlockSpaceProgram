package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HandoffMotionTest {
    @Test
    public void changingFramesKeepsShipAndCameraTogether() {
        var ship = new HandoffMotion.Pose(new Vector3d(480, 6100, -255), new Quaterniond().rotateXYZ(.4, .6, -.2));
        var sourceAnchor = new Vector3d(480.2, 6100.2, -255);
        var targetAnchor = new Vector3d(0, 4096, 0);
        var frameRotation = new Quaterniond().rotationAxis(1.3, 1, 0, 0);
        var viewOffset = new Vector3d(4, -2, 22);
        var oldCamera = ship.toWorld(viewOffset);
        var newShip = HandoffMotion.transform(ship, frameRotation, sourceAnchor, targetAnchor);
        var newCamera = frameRotation.transform(oldCamera.sub(sourceAnchor)).add(targetAnchor);
        assertEquals(0, newCamera.distance(newShip.toWorld(viewOffset)), 1e-10);
    }

    @Test
    public void extrapolatesLinearAndAngularMotionAroundCenterOfMass() {
        var start = new HandoffMotion.Pose(new Vector3d(2, 0, 0), new Quaterniond());
        var motion = HandoffMotion.extrapolate(start, new Vector3d(1, 0, 0), new Vector3d(4, 0, 0),
                new Vector3d(0, -8, 0), new Vector3d(0, 0, 2 * Math.PI), .25);
        assertEquals(0, motion.anchor().distance(new Vector3d(2, .75, 0)), 1e-10);
        assertEquals(0, motion.orientation().transform(new Vector3d(1, 0, 0)).distance(new Vector3d(0, 1, 0)), 1e-10);
    }

    @Test
    public void spinIsInWorldCoordinatesForARotatedShip() {
        var orientation = new Quaterniond().rotateX(Math.PI / 2);
        var start = new HandoffMotion.Pose(new Vector3d(1, 0, 0), orientation);
        var motion = HandoffMotion.extrapolate(start, new Vector3d(), new Vector3d(), new Vector3d(),
                new Vector3d(0, 0, 2 * Math.PI), .25);
        assertEquals(0, motion.anchor().distance(new Vector3d(0, 1, 0)), 1e-10);
        assertEquals(0, motion.orientation().transform(new Vector3d(1, 0, 0)).distance(new Vector3d(0, 1, 0)), 1e-10);
    }

    @Test
    public void firstFrameCatchesUpAfterRendererRebuild() {
        assertEquals(.63, HandoffMotion.advance(0, .60, .03), 1e-12);
        assertEquals(.85, HandoffMotion.advance(.63, .60, .60), 1e-12);
    }

    @Test
    public void stallsAfterAQuarterSecondAndResumesOnServerProgress() {
        double elapsed = 0;
        for (int frame = 1; frame <= 300; frame++) {
            elapsed = HandoffMotion.advance(elapsed, 0, frame * .02);
        }
        assertEquals(.25, elapsed, 1e-12);
        elapsed = HandoffMotion.advance(elapsed, .20, 0);
        assertEquals(.25, elapsed, 1e-12);
        elapsed = HandoffMotion.advance(elapsed, .30, .02);
        assertEquals(.32, elapsed, 1e-12);
    }
}
