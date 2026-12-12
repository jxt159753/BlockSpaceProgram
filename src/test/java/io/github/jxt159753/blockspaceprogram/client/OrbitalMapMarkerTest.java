package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import org.junit.Test;

public class OrbitalMapMarkerTest {
    @Test
    public void radialPredictionUsesGravityInBothTimeDirectionsAndStopsAtTheLimit() {
        var sample = OrbitalMapMarker.Sample.ballistic(5, new OrbitVector(100, 0, 0), new OrbitVector(10, 0, 0),
                40_000, time -> new OrbitVector(0, 20 * time, 0));

        assertEquals(new OrbitVector(108, 120, 0), sample.position(6));
        assertEquals(new OrbitVector(88, 80, 0), sample.position(4));
        assertEquals(new OrbitVector(112, 140, 0), sample.position(8));
        assertEquals(new OrbitVector(72, 60, 0), sample.position(2));
    }

    @Test
    public void overlappingCorrectionsStartAtTheCurrentDisplayedPosition() {
        var marker = new OrbitalMapMarker(line(0));
        assertEquals(0, marker.retarget(line(40), 0, 1).x(), 1e-9);
        assertEquals(30, marker.position(0.1, 1.125).x(), 1e-9);

        assertEquals(30, marker.retarget(line(80), 0.1, 1.125).x(), 1e-9);
        assertEquals(75, marker.position(0.25, 1.25).x(), 1e-9);
        assertEquals(120, marker.position(0.4, 1.375).x(), 1e-9);
    }

    @Test
    public void aCorrectionOverOneKilometerSnapsAndDiscardsAnyPreviousOffset() {
        var marker = new OrbitalMapMarker(line(0));
        marker.retarget(line(1_000), 0, 1);
        assertEquals(0, marker.position(0, 1).x(), 1e-9);

        assertEquals(1_001, marker.retarget(line(1_001), 0, 1).x(), 1e-9);
        assertEquals(1_011, marker.position(0.1, 1.1).x(), 1e-9);
    }

    @Test
    public void normalSpeedClockKeepsMovingWhenPacketsArriveEarlyOrLate() {
        var clock = new OrbitalMapClock();
        double[] arrivalTimes = {0, 1.2, 2.1, 3.15, 4.12, 5.2};
        int packet = 0;
        double last = clock.update(0.15, 0, true);
        for (int frame = 1; frame <= 360; frame++) {
            double time = frame / 60.0;
            if (packet + 1 < arrivalTimes.length && time >= arrivalTimes[packet + 1]) {
                packet++;
            }
            double raw = packet + Math.min(1, time - arrivalTimes[packet]) + 0.15;
            double displayed = clock.update(raw, time, true);
            double speed = (displayed - last) * 60;
            assertTrue(speed >= 0.8 && speed <= 1.2);
            last = displayed;
        }

        assertEquals(40, clock.update(40, 6.02, true), 0);
        assertEquals(55, clock.update(55, 6.04, false), 0);
        assertEquals(56, clock.update(56, 6.06, true), 0);
    }

    @Test
    public void stoppedClockDoesNotRewindAnExpiredMarker() {
        var clock = new OrbitalMapClock();
        var marker = new OrbitalMapMarker(line(0));
        for (int frame = 0; frame <= 360; frame++) {
            double elapsed = frame / 60.0;
            double displayed = clock.update(Math.min(1, elapsed), elapsed, true);
            if (elapsed >= 3) {
                assertEquals(200, marker.position(displayed, elapsed).x(), 1e-9);
            }
        }
    }

    private static OrbitalMapMarker.Sample line(double origin) {
        return new OrbitalMapMarker.Sample(0, seconds -> new OrbitVector(origin + 100 * seconds, 0, 0));
    }
}
