package io.github.jxt159753.blockspaceprogram.client;

import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.client.FlightInstrumentLayout.*;
import static org.junit.Assert.*;

public class FlightInstrumentLayoutTest {
    private static final float EPSILON = 0.01F;

    @Test
    public void placesTheDialOnTheHotbarCentrelineWithSpaceForTheCrosshair() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}}) {
            int width = size[0];
            int height = size[1];
            for (int clearance : new int[] {25, 43, 56}) {
                var layout = place(width, height, clearance, false, 0, 0);
                var dial = layout.dial();
                assertEquals(width / 2, dial.x(), EPSILON);
                assertTrue(dial.scale() > 0 && dial.scale() <= 1);
                assertTrue(dial.y() >= height / 2F + 10 - EPSILON);
                assertEquals(height - clearance, dial.y() + dial.scale() * DIAL_HEIGHT, EPSILON);
                assertTrue(layout.speed().x() + TAPE_WIDTH * layout.speed().scale() + GAP
                        <= dial.x() - DIAL_HALF_WIDTH * dial.scale() + EPSILON);
                assertTrue(dial.x() + DIAL_HALF_WIDTH * dial.scale() + GAP <= layout.altitude().x() + EPSILON);
            }
        }
    }

    @Test
    public void keepsTheCentreOfTheViewClearInCreativeAndSurvival() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {480, 270}, {640, 360}}) {
            int height = size[1];
            for (int clearance : new int[] {25, 43}) {
                var layout = place(size[0], height, clearance, false, 0, 0);
                var dial = layout.dial();
                assertTrue(dial.y() >= height * 0.6F - EPSILON);
                assertTrue(96 * FACE_SCALE * dial.scale() <= height * 0.22F);
                assertTrue(layout.systems(143).x() >= size[0] * 0.70F);
                assertTrue(layout.speed().x() + TAPE_WIDTH * layout.speed().scale() <= size[0] * 0.26F);
            }
        }
    }

    @Test
    public void mirrorsTheFlightTapesOutsideTheHotbar() {
        for (int width : new int[] {427, 480, 640}) {
            var layout = place(width, 270, 25, false, 0, 0);
            assertEquals(0.75F, layout.speed().scale(), EPSILON);
            float tapeWidth = TAPE_WIDTH * layout.speed().scale();
            assertEquals(MARGIN, layout.speed().x(), EPSILON);
            assertEquals(width - MARGIN, layout.altitude().x() + tapeWidth, EPSILON);
            assertEquals(layout.speed().y(), layout.altitude().y(), EPSILON);
            assertTrue(layout.speed().x() + tapeWidth <= width / 2 - 91);
            assertTrue(layout.altitude().x() >= width / 2 + 91);
        }
    }

    @Test
    public void onlyTheRightSideMovesForSubtitlesAndEffects() {
        var base = place(427, 240, 43, false, 0, 0);
        var crowded = place(427, 240, 43, false, 3, 26);
        assertEquals(base.dial(), crowded.dial());
        assertEquals(base.speed(), crowded.speed());
        assertEquals(240 - MARGIN - 60, crowded.altitude().y() + TAPE_HEIGHT * crowded.altitude().scale(), EPSILON);
        var systems = crowded.systems(143);
        assertEquals(MARGIN + 26, systems.y(), EPSILON);
        assertEquals(427 - MARGIN, systems.x() + SYSTEMS_WIDTH * systems.scale(), EPSILON);
        assertTrue(systems.y() + systems.scale() * 143 <= crowded.altitude().y() - GAP + EPSILON);
        assertTrue(systems.scale() > 0 && systems.scale() < 1);
    }

    @Test
    public void clearsTheOffhandChatAndStatusBarsOnNarrowScreens() {
        int height = 240 - CHAT_INPUT_HEIGHT;
        for (int width : new int[] {320, 384, 427, 480}) {
            var layout = place(width, height, 56, true, 0, 0);
            var speed = layout.speed();
            assertTrue(speed.scale() > 0);
            assertTrue(speed.x() + TAPE_WIDTH * speed.scale() <= width / 2 - 117
                    || speed.y() + TAPE_HEIGHT * speed.scale() <= height - 56 + EPSILON);
            var guidance = layout.guidance(92, 100);
            assertTrue(guidance.scale() > 0);
            assertTrue(guidance.y() + 100 * guidance.scale() + GAP <= speed.y() + EPSILON);
        }
    }

    @Test
    public void wideChatClearsTheDialAndLeavesTheCrosshairAndItemNameVisible() {
        for (int height : new int[] {240, 270, 360}) {
            var layout = place(427, height, 43, true, 1, 0);
            int bottom = layout.chatBottom(height, 328, true);
            assertTrue(bottom + GAP <= layout.dial().y());
            assertTrue(bottom <= height / 2 - 8 || bottom >= height / 2 + 18);
            assertTrue(height - layout.messageHeight(height, bottom, true) + 9 < bottom - 9);
            int besideDial = (int) layout.speed().y() - GAP;
            assertEquals(besideDial, layout.chatBottom(height, 100, true));
            assertEquals(besideDial, layout.chatBottom(height, 328, false));
        }
    }

    @Test
    public void shorterOrbitTapesHaveTheSameBottomAndReleaseSpaceAboveThem() {
        var surface = place(427, 240, 43, false, 3, 26);
        var orbit = surface.withTapeHeights(44, 32);
        assertEquals(surface.dial(), orbit.dial());
        assertEquals(240 - MARGIN, orbit.speed().y() + 44 * orbit.speed().scale(), EPSILON);
        assertEquals(240 - MARGIN - 60, orbit.altitude().y() + 32 * orbit.altitude().scale(), EPSILON);
        assertTrue(orbit.systems(143).scale() > surface.systems(143).scale());
    }

    @Test
    public void bothSidesStayClearOfTheDialWithDockingAndManeuverGuidance() {
        for (int width : new int[] {320, 384, 427, 480}) {
            for (int clearance : new int[] {25, 43, 56}) {
                var layout = place(width, 240, clearance, true, 0, 0);
                int bottom = layout.stagingBottom(100);
                var staging = FlightStagingLayout.place(width, bottom, 23, new int[] {31, 22, 22, 13});
                assertTrue(staging.shown() > 0);
                int stagingEnd = FlightStagingLayout.Y + Math.round(staging.height() * staging.scale());
                assertTrue(stagingEnd <= bottom);
                var guidance = layout.guidance(stagingEnd + GAP, 100);
                assertTrue(guidance.scale() > 0);
                assertTrue(guidance.y() + 100 * guidance.scale() + GAP <= layout.speed().y() + EPSILON);
                var systems = layout.systems(143);
                assertTrue(systems.scale() > 0);
                assertTrue(systems.y() + 143 * systems.scale() + GAP <= layout.altitude().y() + EPSILON);
                var dial = layout.dial();
                float radius = DIAL_HALF_WIDTH * dial.scale();
                assertTrue(guidance.y() + 100 * guidance.scale() <= dial.y() - GAP + EPSILON
                        || guidance.x() + GUIDANCE_WIDTH * guidance.scale() + GAP <= dial.x() - radius + EPSILON);
                assertTrue(systems.y() + 143 * systems.scale() <= dial.y() - GAP + EPSILON
                        || systems.x() >= dial.x() + radius + GAP - EPSILON);
            }
        }
    }

    @Test
    public void reservesRoomForAllStatusLampsBeforeTheStageNumber() {
        assertEquals(0, engineCountWidth(0));
        assertEquals(14, engineCountWidth(14));
        int solarRight = PAD + 4 * LAMP_STEP + engineCountWidth(64) + 9;
        assertTrue(solarRight < SYSTEMS_WIDTH - PAD - STAGE_WIDTH);
    }
}
