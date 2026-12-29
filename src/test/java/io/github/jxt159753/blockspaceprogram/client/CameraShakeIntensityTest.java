package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraShakeIntensityTest {
    private static final double EPSILON = 1.0e-9;

    @Test
    public void thrustAndDynamicPressureContributeIndependently() {
        assertEquals(CameraShakeIntensity.NONE, CameraShakeIntensity.crew(0, 0));
        var both = CameraShakeIntensity.crew(15, 8_000);
        assertEquals(0.12, both.engine(), EPSILON);
        assertEquals(0.225, both.airflow(), EPSILON);
        assertEquals(new CameraShakeIntensity(both.engine(), 0), CameraShakeIntensity.crew(15, 0));
        assertEquals(new CameraShakeIntensity(0, both.airflow()), CameraShakeIntensity.crew(0, 8_000));
        assertTrue(CameraShakeIntensity.crew(30, 8_000).engine() > both.engine());
        assertTrue(CameraShakeIntensity.crew(15, 16_000).airflow() > both.airflow());
        var extreme = CameraShakeIntensity.crew(1.0e6, 1.0e6);
        assertTrue(extreme.engine() + extreme.airflow() < 0.69);
    }

    @Test
    public void buffetingUsesItsOwnSlowerNoiseWhileBlastsKeepTheFastResponse() {
        var engine = CameraShakeIntensity.crew(15, 0);
        var airflow = CameraShakeIntensity.crew(0, 8_000);
        double fast = engine.roll(95, 0, (time, slice) -> time) / engine.engine();
        double slow = airflow.roll(95, 0, (time, slice) -> time) / airflow.airflow();
        assertTrue(slow > 0 && slow < fast);

        var both = CameraShakeIntensity.crew(15, 8_000);
        assertEquals(both.engine() + 0.3 - both.airflow(),
                both.roll(95, 0.3, (time, slice) -> slice == 0 ? 1 : -1), EPSILON);
        assertEquals(0, CameraShakeIntensity.NONE.roll(95, 0, (time, slice) -> 1), EPSILON);
    }

    @Test
    public void engineRespondsFasterAndCutoffLeavesAirflowAlone() {
        var both = CameraShakeIntensity.crew(15, 8_000);
        var rising = CameraShakeIntensity.NONE.approach(both, 80);
        assertTrue(rising.airflow() > 0 && rising.engine() < both.engine());
        assertTrue(rising.engine() / both.engine() > rising.airflow() / both.airflow());

        var coasting = both.approach(CameraShakeIntensity.crew(0, 8_000), 200);
        assertTrue(coasting.engine() > 0 && coasting.engine() < both.engine());
        assertEquals(both.airflow(), coasting.airflow(), EPSILON);
        assertEquals(CameraShakeIntensity.NONE, coasting.approach(CameraShakeIntensity.NONE, 1_500));
    }

    @Test
    public void smoothingDependsOnElapsedTimeInsteadOfFrameCount() {
        var target = CameraShakeIntensity.crew(50, 55_000);
        var single = CameraShakeIntensity.NONE.approach(target, 200);
        var split = CameraShakeIntensity.NONE;
        for (int delta : new int[] {16, 17, 0, 33, 54, 80}) {
            split = split.approach(target, delta);
        }
        assertEquals(single.engine(), split.engine(), EPSILON);
        assertEquals(single.airflow(), split.airflow(), EPSILON);
    }

    @Test
    public void observerShakeFallsToZeroAtTheNozzleRange() {
        double near = CameraShakeIntensity.weightedThrust(40_000, 20);
        double far = CameraShakeIntensity.weightedThrust(40_000, 50);
        var atNozzle = CameraShakeIntensity.observer(CameraShakeIntensity.weightedThrust(40_000, 0));
        assertEquals(0.35, atNozzle.engine(), EPSILON);
        assertEquals(0, atNozzle.airflow(), EPSILON);
        assertTrue(CameraShakeIntensity.observer(near).engine() > CameraShakeIntensity.observer(far).engine());
        assertTrue(CameraShakeIntensity.observer(far).engine() > 0);
        assertTrue(CameraShakeIntensity.observer(2 * near).engine() > CameraShakeIntensity.observer(near).engine());
        assertEquals(0, CameraShakeIntensity.weightedThrust(40_000, 64), EPSILON);
        assertEquals(0, CameraShakeIntensity.weightedThrust(40_000, 65), EPSILON);
        assertEquals(CameraShakeIntensity.NONE, CameraShakeIntensity.observer(0));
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
