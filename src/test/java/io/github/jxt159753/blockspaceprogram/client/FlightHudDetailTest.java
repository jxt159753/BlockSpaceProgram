package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.client.FlightHudDetail.*;
import static org.junit.Assert.*;

public class FlightHudDetailTest {
    @Test
    public void cyclesThroughThreeLevelsAndHonorsQuickSuccessivePresses() {
        assertEquals(COMPACT, FULL.advance(1));
        assertEquals(MINIMAL, COMPACT.advance(1));
        assertEquals(FULL, MINIMAL.advance(1));
        assertEquals(MINIMAL, FULL.advance(2));
        assertEquals(COMPACT, COMPACT.advance(3));
    }

    @Test
    public void onlyPilotsHaveADialAndMinimalClearsTheCentre() {
        assertTrue(FULL.showsDial(true));
        assertTrue(COMPACT.showsDial(true));
        assertFalse(MINIMAL.showsDial(true));
        for (var detail : values()) {
            assertFalse(detail.showsDial(false));
        }
    }

    @Test
    public void compactKeepsLandingReadingsAndMinimalKeepsJustTheTwoPrimaryReadouts() {
        var full = FULL.rows(42, 100, 3);
        var compact = COMPACT.rows(42, 100, 3);
        var minimal = MINIMAL.rows(42, 100, 3);
        assertEquals(new TapeRows(true, true, true, true), full);
        assertEquals(new TapeRows(false, true, true, false), compact);
        assertEquals(new TapeRows(false, false, false, false), minimal);
        assertEquals(FlightInstrumentLayout.TAPE_HEIGHT, full.speedHeight());
        assertEquals(FlightInstrumentLayout.TAPE_HEIGHT, full.altitudeHeight());
        assertEquals(44, compact.speedHeight());
        assertEquals(44, compact.altitudeHeight());
        assertEquals(32, minimal.speedHeight());
        assertEquals(32, minimal.altitudeHeight());
    }

    @Test
    public void unavailableReadingsLeaveNoBlankRowsAndDoNotMoveTheSphere() {
        var base = FlightInstrumentLayout.place(427, 240, 43, true, 1, 0);
        for (var detail : values()) {
            var orbit = detail.rows(Double.NaN, Double.NaN, Double.NaN);
            assertEquals(32, orbit.altitudeHeight());
            assertEquals(detail == MINIMAL ? 32 : 44, orbit.speedHeight());
            var layout = base.withTapeHeights(orbit.speedHeight(), orbit.altitudeHeight());
            assertEquals(base.dial(), layout.dial());
            assertEquals(240 - FlightInstrumentLayout.MARGIN,
                    layout.speed().y() + orbit.speedHeight() * layout.speed().scale(), 0.01F);
        }
        var air = FULL.rows(0, Double.NaN, 1);
        assertEquals(new TapeRows(true, true, false, true), air);
        assertEquals(44, air.altitudeHeight());
    }
}
