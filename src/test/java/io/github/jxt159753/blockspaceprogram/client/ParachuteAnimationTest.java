package io.github.jxt159753.blockspaceprogram.client;

import java.util.UUID;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ParachuteAnimationTest {
    private static final UUID SHIP = UUID.fromString("3aa6a6af-efdc-40eb-8ec1-5984a1005adc");
    private static final Vector3dc ANCHOR = new Vector3d(0, 4, 0);
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final Vector3dc SINGLE = new Vector3d();
    private static final double RADIUS = 10;
    private static final double TETHER = 16;
    private static final double EPS = 1e-8;

    @Test
    public void lowSpeedUsesWorldUpAndSwayStaysWithinSixDegrees() {
        var side = new Vector3d(1, 0, 0);
        assertEquals(1, ParachuteAnimation.targetDirection(side, side, 0).dot(UP), EPS);

        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var descent = new Vector3d(0, 4, 0);
        for (int frame = 0; frame < 1800; frame++) {
            double seconds = frame / 60.0;
            var wind = seconds < 1 ? descent : new Vector3d(0.8 * Math.cos(frame), 0, 0.8 * Math.sin(frame));
            var canopy = animation.deploy(ANCHOR, wind, SINGLE, TETHER, true, 1, 1.0 / 60);
            double tilt = Math.toDegrees(canopy.axis().angle(UP));
            assertTrue("tilt: " + tilt, tilt >= 3 - EPS && tilt <= 6 + EPS);
        }
    }

    @Test
    public void windShiftOvershootsButRespectsBothTurnLimits() {
        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var previous = animation.deploy(ANCHOR, new Vector3d(0, 4, 0), SINGLE, TETHER, true, 1, 1.0 / 60);
        var side = new Vector3d(8, 0, 0);
        double greatestTilt = 0;
        for (int index = 0; index < 180; index++) {
            double seconds = index == 8 ? 0.25 : 1.0 / 60;
            var current = animation.deploy(ANCHOR, side, SINGLE, TETHER, true, 1, seconds);
            double turn = previous.axis().angle(current.axis());
            assertTrue(turn <= ParachuteAnimation.MAX_FRAME_TURN + EPS);
            assertTrue(turn <= ParachuteAnimation.MAX_TURN_RATE * seconds + EPS);
            greatestTilt = Math.max(greatestTilt, Math.toDegrees(current.axis().angle(UP)));
            previous = current;
        }
        assertTrue("wind shift reached " + greatestTilt, greatestTilt > 96);
    }

    @Test
    public void groundRetractionFlattensAndThenShrinks() {
        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var from = animation.deploy(ANCHOR, new Vector3d(0, 5, 0), SINGLE, TETHER, true, 1, 0);
        animation.startClosing(from, 0.5, 0);
        var flat = animation.retract(ANCHOR, 1.5);
        assertNotNull(flat);
        assertEquals(from.radius() * 0.7, flat.radius(), EPS);
        assertTrue(flat.height() < flat.radius() * 0.05);
        assertEquals(1, flat.slack(), EPS);
        var smaller = animation.retract(ANCHOR, 0.25);
        assertTrue(smaller.radius() < flat.radius());
        assertNull(animation.retract(ANCHOR, ParachuteAnimation.GROUND_CLOSE_TIME - 1.75));
    }

    @Test
    public void airborneRetractionDriftsIndependentlyAndEndsWithinTwoSeconds() {
        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var from = animation.deploy(ANCHOR, new Vector3d(0, 8, 0), SINGLE, TETHER, true, 1, 0);
        animation.startClosing(from, 8, 0);
        var distantAttachment = new Vector3d(100, 100, 100);
        var drifting = animation.retract(distantAttachment, 0.5);
        assertTrue(drifting.rim().y() > from.rim().y());
        assertEquals(from.rim().x(), drifting.rim().x(), EPS);
        assertTrue(drifting.axis().angle(from.axis()) > 0);
        assertTrue(drifting.anchor().distance(distantAttachment) > 100);
        assertNotNull(animation.retract(distantAttachment, 1.25));
        assertNull(animation.retract(distantAttachment, ParachuteAnimation.AIR_CLOSE_TIME - 1.75));
    }

    @Test
    public void aZeroSpeedSampleWithoutTerrainStillReleasesTheCanopy() {
        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var from = animation.deploy(ANCHOR, new Vector3d(0, 8, 0), SINGLE, TETHER, true, 1, 0);
        animation.startClosing(from, 0, Double.NaN);
        var drifting = animation.retract(ANCHOR, 0.5);
        assertTrue(drifting.rim().y() > from.rim().y());
        assertEquals(from.radius(), drifting.radius(), EPS);
    }

    @Test
    public void semiOpenIsLongAndFullOpeningPeaksAtEightPercent() {
        var animation = new ParachuteAnimation(SHIP, 0, RADIUS, 2);
        var wind = new Vector3d(0, 6, 0);
        var sleeve = animation.deploy(ANCHOR, wind, SINGLE, TETHER, false, 1, 0);
        assertEquals(0.20 * RADIUS, sleeve.radius(), EPS);
        assertTrue(sleeve.height() > 0.85 * (TETHER + 0.45 * RADIUS));
        animation.deploy(ANCHOR, wind, SINGLE, TETHER, true, 0, 0);
        var peak = animation.deploy(ANCHOR, wind, SINGLE, TETHER, true, 1, 2);
        assertEquals(RADIUS * 1.08, peak.radius(), EPS);
        var settled = animation.deploy(ANCHOR, wind, SINGLE, TETHER, true, 1, 0.5);
        assertTrue(Math.abs(settled.radius() / RADIUS - 1) <= 0.03 + EPS);
    }
}
