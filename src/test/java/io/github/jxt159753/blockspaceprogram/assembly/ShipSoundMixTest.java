package io.github.jxt159753.blockspaceprogram.assembly;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShipSoundMixTest {
    private static final float TOLERANCE = 1.0E-6F;

    @Test
    public void outsideGainFollowsDensity() {
        assertEquals(1, ShipSoundMix.gain(1, false), TOLERANCE);
        assertEquals(0.5, ShipSoundMix.gain(0.5F, false), TOLERANCE);
        assertEquals(0, ShipSoundMix.gain(0, false), TOLERANCE);
        assertEquals(1, ShipSoundMix.gain(1.5F, false), TOLERANCE);
    }

    @Test
    public void onboardGainRetainsCabinSoundInVacuum() {
        assertEquals(1, ShipSoundMix.gain(1, true), TOLERANCE);
        assertEquals(0.65, ShipSoundMix.gain(0.5F, true), TOLERANCE);
        assertEquals(0.30, ShipSoundMix.gain(0, true), TOLERANCE);
        assertEquals(1, ShipSoundMix.gain(1.5F, true), TOLERANCE);
    }

    @Test
    public void onboardPitchDropsWithDensity() {
        assertEquals(1, ShipSoundMix.pitch(1, true), TOLERANCE);
        assertEquals(0.94, ShipSoundMix.pitch(0.5F, true), TOLERANCE);
        assertEquals(0.88, ShipSoundMix.pitch(0, true), TOLERANCE);
        assertEquals(1, ShipSoundMix.pitch(0.5F, false), TOLERANCE);
    }

    @Test
    public void onboardEngineFloorRemainsAudibleInVacuum() {
        float floor = ShipSoundMix.onboardEngineGain(0);
        assertEquals(0.35, floor, TOLERANCE);
        assertTrue(floor * ShipSoundMix.gain(0, true) >= 0.10F);
    }

    @Test
    public void onboardEngineGainIncreasesAndPreservesFullScale() {
        float quiet = ShipSoundMix.onboardEngineGain(0.04F);
        float loud = ShipSoundMix.onboardEngineGain(0.63F);
        assertTrue(quiet > ShipSoundMix.onboardEngineGain(0));
        assertTrue(loud > quiet);
        assertTrue(loud >= 0.63F);
        assertEquals(1, ShipSoundMix.onboardEngineGain(1), TOLERANCE);
    }
}
