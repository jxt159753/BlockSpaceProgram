package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.*;

public class FlightInstrumentLayoutTest {
    @Test
    public void fitsBesideHotbarAtCommonSizes() {
        assertEquals(new FlightInstrumentLayout(336, 107, 1), FlightInstrumentLayout.place(480, 270, 0, 155));
        assertEquals(new FlightInstrumentLayout(496, 197, 1), FlightInstrumentLayout.place(640, 360, 0, 155));
        assertEquals(new FlightInstrumentLayout(816, 377, 1), FlightInstrumentLayout.place(960, 540, 0, 155));
    }

    @Test
    public void clearsTheChatInputAt480By270() {
        assertEquals(new FlightInstrumentLayout(336, 93, 1),
                FlightInstrumentLayout.place(480, 270 - FlightInstrumentLayout.CHAT_INPUT_HEIGHT, 0, 155));
    }

    @Test
    public void clearsStatusBarsAt427By240() {
        assertEquals(new FlightInstrumentLayout(283, 33, 1), FlightInstrumentLayout.place(427, 240, 0, 155));
    }

    @Test
    public void clearsSubtitlesAndFitsTallStacksAtNarrowSizes() {
        assertEquals(new FlightInstrumentLayout(336, 47, 1), FlightInstrumentLayout.place(480, 270, 3, 155));
        int stackHeight = 210;
        var layout = FlightInstrumentLayout.place(427, 240, 2, stackHeight);
        assertTrue(layout.scale() < 1);
        assertEquals(8, layout.y(), 0.01);
        assertEquals(182, layout.y() + stackHeight * layout.scale(), 0.01);
        assertEquals(419, layout.x() + FlightInstrumentLayout.WIDTH * layout.scale(), 0.01);
    }
}
