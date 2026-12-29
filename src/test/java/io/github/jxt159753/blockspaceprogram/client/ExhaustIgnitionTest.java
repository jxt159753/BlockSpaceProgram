package io.github.jxt159753.blockspaceprogram.client;

import java.util.BitSet;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ExhaustIgnitionTest {
    @Test
    public void burstStartsImmediatelyAndDoesNotRepeatDuringContinuousThrust() {
        var ignition = new ExhaustIgnition();
        var firing = new BitSet();
        firing.set(0);
        ignition.tick(firing);
        assertTrue(ignition.justStarted(0));
        double first = ignition.steamCount(0, 20, 0, 1);
        assertEquals(28, first, 0);
        for (int age = 1; age <= 12; age++) {
            ignition.tick(firing);
            assertFalse(ignition.justStarted(0));
            assertEquals(first * (1 - age / 12.0), ignition.steamCount(0, 20, 0, 1), 1e-9);
        }
        ignition.tick(firing);
        assertEquals(0, ignition.steamCount(0, 20, 0, 1), 0);
    }

    @Test
    public void otherEnginesCanStartStopAndRestartIndependently() {
        var ignition = new ExhaustIgnition();
        var firing = new BitSet();
        firing.set(0);
        ignition.tick(firing);
        firing.set(3);
        ignition.tick(firing);
        assertFalse(ignition.justStarted(0));
        assertTrue(ignition.justStarted(3));
        assertEquals(0, ignition.steamCount(1, 5, 0, 1), 0);
        firing.clear(3);
        ignition.tick(firing);
        assertEquals(0, ignition.steamCount(3, 5, 0, 1), 0);
        firing.set(3);
        ignition.tick(firing);
        assertTrue(ignition.justStarted(3));
        assertFalse(ignition.justStarted(0));
    }

    @Test
    public void requiresANearbyImpactAndEnoughAir() {
        var ignition = new ExhaustIgnition();
        var firing = new BitSet();
        firing.set(0);
        ignition.tick(firing);
        double count = ignition.steamCount(0, 4, 1, 1);
        assertTrue(count > 0);
        assertTrue(count > ignition.steamCount(0, 2, 1, 1));
        assertTrue(count > ignition.steamCount(0, 4, 4, 1));
        assertTrue(count > ignition.steamCount(0, 4, 1, 0.5));
        assertEquals(0, ignition.steamCount(0, 0, 1, 1), 0);
        assertEquals(0, ignition.steamCount(0, 4, 1, 0), 0);
        assertEquals(0, ignition.steamCount(0, 4, 1, 0.02), 0);
        assertEquals(0, ignition.steamCount(0, 4, 8, 1), 0);
    }
}
