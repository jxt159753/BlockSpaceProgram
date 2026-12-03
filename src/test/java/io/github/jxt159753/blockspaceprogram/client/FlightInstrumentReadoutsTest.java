package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentReadouts.*;
import static org.junit.Assert.*;

public class FlightInstrumentReadoutsTest {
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
}
