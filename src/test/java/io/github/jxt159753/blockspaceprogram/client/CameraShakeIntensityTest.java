package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraShakeIntensityTest {
    private static final double EPSILON = 1.0e-9;

    @Test
    public void thrustAndDynamicPressureContributeIndependently() {
        assertEquals(0, CameraShakeIntensity.crew(0, 0), EPSILON);
        assertEquals(0.35, CameraShakeIntensity.crew(15, 0), EPSILON);
        assertEquals(0.55, CameraShakeIntensity.crew(0, 8_000), EPSILON);
        assertEquals(0.90, CameraShakeIntensity.crew(15, 8_000), EPSILON);
        assertTrue(CameraShakeIntensity.crew(30, 8_000) > CameraShakeIntensity.crew(15, 8_000));
        assertTrue(CameraShakeIntensity.crew(15, 16_000) > CameraShakeIntensity.crew(15, 8_000));
        assertTrue(CameraShakeIntensity.crew(1.0e6, 1.0e6) < 1.8);
    }

    @Test
    public void observerShakeFallsToZeroAtTheNozzleRange() {
        double near = CameraShakeIntensity.weightedThrust(40_000, 20);
        double far = CameraShakeIntensity.weightedThrust(40_000, 50);
        assertEquals(0.35, CameraShakeIntensity.observer(CameraShakeIntensity.weightedThrust(40_000, 0)), EPSILON);
        assertTrue(CameraShakeIntensity.observer(near) > CameraShakeIntensity.observer(far));
        assertTrue(CameraShakeIntensity.observer(far) > 0);
        assertTrue(CameraShakeIntensity.observer(2 * near) > CameraShakeIntensity.observer(near));
        assertEquals(0, CameraShakeIntensity.weightedThrust(40_000, 64), EPSILON);
        assertEquals(0, CameraShakeIntensity.weightedThrust(40_000, 65), EPSILON);
        assertEquals(0, CameraShakeIntensity.observer(0), EPSILON);
    }

    @Test
    public void explosionShakeAttenuatesAndEndsAfterOneImpulse() {
        assertEquals(1.1, CameraShakeIntensity.explosion(3, 0), EPSILON);
        assertTrue(CameraShakeIntensity.explosion(3, 5) > CameraShakeIntensity.explosion(3, 10));
        assertTrue(CameraShakeIntensity.explosion(6, 10) > CameraShakeIntensity.explosion(3, 10));
        assertEquals(0, CameraShakeIntensity.explosion(3, 24), EPSILON);
        assertEquals(0, CameraShakeIntensity.blastEnvelope(0), EPSILON);
        assertTrue(CameraShakeIntensity.blastEnvelope(40) > CameraShakeIntensity.blastEnvelope(20));
        assertTrue(CameraShakeIntensity.blastEnvelope(40) > CameraShakeIntensity.blastEnvelope(200));
        assertTrue(CameraShakeIntensity.blastEnvelope(200) > 0);
        assertEquals(0, CameraShakeIntensity.blastEnvelope(420), EPSILON);
    }
}
