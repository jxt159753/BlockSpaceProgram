package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3d;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentReadouts.*;
import static org.junit.Assert.*;

public class FlightInstrumentReadoutsTest {
    @Test
    public void horizontalBearingUsesNorthAsNegativeZ() {
        assertEquals("north", bearing(0, -1));
        assertEquals("northeast", bearing(1, -1));
        assertEquals("east", bearing(1, 0));
        assertEquals("southeast", bearing(1, 1));
        assertEquals("south", bearing(0, 1));
        assertEquals("southwest", bearing(-1, 1));
        assertEquals("west", bearing(-1, 0));
        assertEquals("northwest", bearing(-1, -1));
    }

    @Test
    public void burnHeightUsesLocalGravityAndFailsClosedAtUnitThrustToWeight() {
        assertEquals(20, ignitionHeight(-20, 2, 10), 1e-10);
        assertEquals(80, ignitionHeight(-40, 2, 10), 1e-10);
        assertEquals(125, ignitionHeight(-20, 2, 1.6), 1e-10);
        assertTrue(Double.isInfinite(ignitionHeight(-1, 1, 9.8)));
        assertTrue(Double.isInfinite(ignitionHeight(-1, 0.5, 9.8)));
        assertTrue(Double.isNaN(ignitionHeight(-1, Double.NaN, 9.8)));
    }

    @Test
    public void formatsSpeedAndChangesUnitsAtTenKilometers() {
        assertEquals("999", speed(999.4));
        assertEquals("1,000", speed(999.5));
        assertEquals("↓12", verticalSpeed(-11.9));
        assertEquals("↑23", verticalSpeed(23.1));
        assertEquals("—", verticalSpeed(Double.NaN));
        assertEquals(new Distance("9999", false), distance(9999));
        assertEquals(new Distance("10.0", true), distance(10_000));
        assertEquals(new Distance("-12.3", true), distance(-12_345));
        assertEquals(new Distance("—", false), distance(Double.NaN));
    }

    @Test
    public void colorsRespectWarningThresholdsAndBlinkTwicePerSecond() {
        assertEquals(AMBER, heatColor(0.699F, 0));
        assertEquals(ORANGE, heatColor(0.7F, 0));
        assertEquals(ORANGE, heatColor(1, 250));
        assertEquals(WARNING, heatColor(1.01F, 249));
        assertEquals(INACTIVE, heatColor(1.01F, 250));
        assertEquals(WARNING, heatColor(1.01F, 500));
        assertEquals(WARNING, resourceColor(fraction(9, 100), AMBER));
        assertEquals(AMBER, resourceColor(fraction(10, 100), AMBER));
        assertEquals(ELECTRIC, resourceColor(fraction(0, 0), ELECTRIC));
        assertEquals(1, fraction(101, 100), 0);
    }

    @Test
    public void minimalHudUsesTheSameWarningThresholdsAsFullInstruments() {
        assertFalse(lowResource(Double.NaN));
        assertFalse(lowResource(0.10));
        assertTrue(lowResource(0.099));
        assertFalse(highHeat(0.699F));
        assertTrue(highHeat(0.70F));
        assertTrue(highHeat(1.01F));
    }

    @Test
    public void formatsAttitudeAndApsisCountdowns() {
        assertEquals("090°", heading(89.7));
        assertEquals("000°", heading(359.9));
        assertEquals("−12°", signedAngle(-12.1));
        assertEquals("+45°", signedAngle(45.4));
        assertEquals("+0°", signedAngle(-0.2));
        assertEquals("42.1", inclination(Math.toRadians(42.13)));
        assertEquals("T−0:00", apsisCountdown(0.99));
        assertEquals("T−59:59", apsisCountdown(3599.9));
        assertEquals("T−1:00:00", apsisCountdown(3600));
        assertEquals("T−1d 0:00:05", apsisCountdown(86405));
    }

    @Test
    public void choosesTheLowestRotatedCornerOfTheShipBounds() {
        var lower = new Vector3d(-1, -2, -3);
        var upper = new Vector3d(4, 6, 7);
        assertEquals(5, heightAboveGround(37, lower, upper, new Vector3d(0, 1, 0), 30), 1e-9);
        assertEquals(0.2, heightAboveGround(37, lower, upper, new Vector3d(0, 0.6, -0.8), 30), 1e-9);
        assertEquals(1, heightAboveGround(37, lower, upper, new Vector3d(0, -1, 0), 30), 1e-9);
    }

    @Test
    public void fitsSpecificForceAtRestInFreeFallAndUnderThrust() {
        var gravity = new Vector3d(0, -9.80665, 0);
        for (double expected : new double[] {0, 1, 2}) {
            var fit = new VelocityFit();
            for (int sample = 0; sample < 5; sample++) {
                double time = sample * 0.2;
                fit.add(time, gravity.mul((1 - expected) * time, new Vector3d()));
            }
            assertEquals(expected, specificForce(fit.acceleration(), gravity), 1e-10);
        }
    }
}
