package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.*;

public class FlightInstrumentLayoutTest {
    private static final int PANEL_HEIGHT = 125;

    @Test
    public void fitsBesideHotbarAtCommonSizes() {
        assertEquals(new FlightInstrumentLayout(336, 137, 1), FlightInstrumentLayout.place(480, 270, 0, PANEL_HEIGHT));
        assertEquals(new FlightInstrumentLayout(496, 227, 1), FlightInstrumentLayout.place(640, 360, 0, PANEL_HEIGHT));
        assertEquals(new FlightInstrumentLayout(816, 407, 1), FlightInstrumentLayout.place(960, 540, 0, PANEL_HEIGHT));
    }

    @Test
    public void clearsTheChatInputAt480By270() {
        assertEquals(new FlightInstrumentLayout(336, 123, 1),
                FlightInstrumentLayout.place(480, 270 - FlightInstrumentLayout.CHAT_INPUT_HEIGHT, 0, PANEL_HEIGHT));
    }

    @Test
    public void clearsStatusBarsAt427By240() {
        assertEquals(new FlightInstrumentLayout(283, 63, 1), FlightInstrumentLayout.place(427, 240, 0, PANEL_HEIGHT));
    }

    @Test
    public void clearsSubtitlesAndFitsTallStacksAtNarrowSizes() {
        assertEquals(new FlightInstrumentLayout(336, 77, 1), FlightInstrumentLayout.place(480, 270, 3, PANEL_HEIGHT));
        int stackHeight = 210;
        var layout = FlightInstrumentLayout.place(427, 240, 2, stackHeight);
        assertTrue(layout.scale() < 1);
        assertEquals(8, layout.y(), 0.01);
        assertEquals(182, layout.y() + stackHeight * layout.scale(), 0.01);
        assertEquals(419, layout.x() + FlightInstrumentLayout.WIDTH * layout.scale(), 0.01);
    }
}
