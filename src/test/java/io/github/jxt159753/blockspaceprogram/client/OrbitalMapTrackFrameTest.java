package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import org.junit.Test;

public class OrbitalMapTrackFrameTest {
    @Test
    public void activeLunarLegFollowsTheCurrentMoon() {
        assertLunarLeg(20, 40, 40);
    }

    @Test
    public void futureLunarLegStaysAtTheEncounter() {
        assertLunarLeg(40, 20, 40);
    }

    @Test
    public void rootLegRetainsAbsoluteSamples() {
        var frame = OrbitalMapTrackFrame.anchored(true, 20, 40, seconds -> {
            throw new AssertionError("Root legs do not need body positions");
        });
        var position = new OrbitVector(7, 11, -17);
        assertSame(position, frame.positionAt(position, 60));
    }

    private static void assertLunarLeg(double from, double now, double anchor) {
        var frame = OrbitalMapTrackFrame.anchored(false, from, now, OrbitalMapTrackFrameTest::moonAt);
        for (double seconds : new double[] { from, 60, 90 }) {
            var relative = new OrbitVector(300 - seconds, 10, -seconds);
            var absolute = moonAt(seconds).add(relative);
            assertEquals(moonAt(anchor).add(relative), frame.positionAt(absolute, seconds));
        }
    }

    private static OrbitVector moonAt(double seconds) {
        return new OrbitVector(4 * seconds, 0, 7 * seconds);
    }
}
