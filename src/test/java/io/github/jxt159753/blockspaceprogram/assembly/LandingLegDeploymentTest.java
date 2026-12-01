package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LandingLegDeploymentTest {
    private static final Vector3d DOWN = new Vector3d(0, -1, 0);
    private static final Vector3d OUT = new Vector3d(1, 0, 0);

    @Test
    public void foldedLegHasNoSupportingStroke() {
        assertEquals(0, side(0).stroke(), 0);
        assertEquals(0, LandingLegDeployment.at(0, DOWN, new Vector3d(), 1, 3, 25, 1.5).stroke(), 0);
    }

    @Test
    public void sideFootSwingsBeforeExtendingAndReversesAlongTheSamePath() {
        var anchor = new Vector3d(0, 1, 0);
        var folded = side(0).foot(anchor);
        assertEquals(0, folded.x, 1.0e-8);
        assertEquals(0.35, folded.y, 1.0e-8);
        assertEquals(side(0).length(), side(0.4).length(), 1.0e-8);
        assertEquals(1, side(0.4).swing(), 0);

        var middle = side(0.7).foot(anchor);
        var deployed = side(1).foot(anchor);
        assertTrue(middle.x > folded.x && middle.x < deployed.x);
        assertTrue(middle.y < folded.y && middle.y > deployed.y);
        assertEquals(3 * Math.sin(Math.toRadians(25)), deployed.x, 1.0e-8);
        assertEquals(1 - 3 * Math.cos(Math.toRadians(25)), deployed.y, 1.0e-8);
        double progress = LandingLegDeployment.advance(0, true, 0.75, 1.5);
        assertEquals(side(0.4).foot(anchor), side(LandingLegDeployment.advance(progress, false, 0.15, 1.5)).foot(anchor));
        assertEquals(1, LandingLegDeployment.advance(progress, true, 0.75, 1.5), 0);
    }

    @Test
    public void bottomFootUsesOnlyTravelAndTheDownAxis() {
        var bottom = LandingLegDeployment.at(1, DOWN, new Vector3d(), 1, 3, 25, 1.5);
        assertEquals(new Vector3d(0, -1.5, 0), bottom.foot(new Vector3d()));
        assertEquals(1.5, bottom.stroke(), 0);
    }

    private static LandingLegDeployment.Pose side(double progress) {
        return LandingLegDeployment.at(progress, DOWN, OUT, 1, 3, 25, 1.5);
    }
}
