package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static org.junit.Assert.*;

public class FlightStagingLayoutTest {
    private static final int HEADER = FlightStagingLayout.HEADER_HEIGHT + FlightStagingLayout.READOUT_HEIGHT;
    private static final int TEN_CHAT_LINES = 90;
    private static final int[] STAGES = {31, 22, 22, 13};

    @Test
    public void fitsFourStagesAt480By270() {
        var panel = FlightStagingLayout.place(480, 270 - 40 - TEN_CHAT_LINES, HEADER, STAGES);
        assertEquals(4, panel.shown());
        assertTrue(FlightStagingLayout.Y + panel.height() <= 270 - 40 - TEN_CHAT_LINES);
        assertTrue(FlightStagingLayout.X + FlightStagingLayout.WIDTH < 480 / 2 - 91);
        assertEquals(20, FlightStagingLayout.Y);
    }

    @Test
    public void leavesRoomForTheOverflowLineAboveChatAt427By240() {
        var panel = FlightStagingLayout.place(427, 240 - 40 - TEN_CHAT_LINES, HEADER, STAGES);
        assertEquals(2, panel.shown());
        assertEquals(110, FlightStagingLayout.Y + panel.height());
        var instruments = FlightInstrumentLayout.place(427, 240, 46, false, 0, 0);
        assertTrue(FlightStagingLayout.Y + panel.height() < instruments.speed().y());
    }

    @Test
    public void scalesTheFirstStageInsteadOfOnlyShowingTheOverflowCount() {
        var panel = FlightStagingLayout.place(427, 84, HEADER, STAGES);
        assertEquals(1, panel.shown());
        assertEquals(84, FlightStagingLayout.Y + Math.round(panel.height() * panel.scale()));
        assertTrue(panel.scale() > 0.9F && panel.scale() < 1);
        assertEquals(0, FlightStagingLayout.place(427, FlightStagingLayout.Y, HEADER, STAGES).shown());
    }

    @Test
    public void showsAtMostFourEvenWhenThereIsMoreRoom() {
        var panel = FlightStagingLayout.place(720, 480 - 40 - TEN_CHAT_LINES, HEADER, new int[] {31, 22, 22, 13, 22, 13});
        assertEquals(4, panel.shown());
        assertEquals(125, panel.height());
    }
}
