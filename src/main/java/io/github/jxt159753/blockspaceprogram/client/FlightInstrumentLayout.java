package io.github.jxt159753.blockspaceprogram.client;

/** All coordinates are GUI pixels. Optional readouts only affect their own side of the screen. */
record FlightInstrumentLayout(Placement dial, Placement speed, Placement altitude, int systemsTop, int width) {
    static final int CHAT_INPUT_HEIGHT = 14;
    static final int MARGIN = 6;
    static final int GAP = 6;
    static final int PAD = 5;
    static final int ROW = 10;
    static final int TAPE_WIDTH = 100;
    static final int TAPE_HEIGHT = 56;
    static final float FACE_SCALE = 0.70F;
    static final int ANGLE_TOP = Math.round(90 * FACE_SCALE);
    static final int DIAL_HEIGHT = ANGLE_TOP + 18;
    static final int DIAL_HALF_WIDTH = 72;
    static final int SYSTEMS_WIDTH = 116;
    static final int SYSTEMS_HEIGHT = 82;
    static final int GUIDANCE_WIDTH = 136;
    static final int LAMP_STEP = 12;
    static final int STAGE_WIDTH = 29;
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int OFFHAND_WIDTH = 26;

    record Placement(float x, float y, float scale) {
        Placement tape(int height) {
            return new Placement(x, y + (TAPE_HEIGHT - height) * scale, scale);
        }
    }

    static int engineCountWidth(int textWidth) {
        return Math.min(textWidth, SYSTEMS_WIDTH - 2 * PAD - STAGE_WIDTH - 5 * LAMP_STEP);
    }

    static FlightInstrumentLayout place(int width, int height, int hotbarClearance, boolean offhand,
            int subtitleRows, int effectsHeight) {
        int center = width / 2;
        int sideRoom = center - MARGIN - GAP;
        int besideHotbar = sideRoom - HOTBAR_HALF_WIDTH - (offhand ? OFFHAND_WIDTH : 0);
        // Cap the side panels at 3/4 size at the usual 240–270 GUI heights.
        float sideScale = Math.clamp(height / 360F, 0.75F, 1);
        boolean raised = besideHotbar < TAPE_WIDTH * 0.75F;
        float available = raised ? sideRoom - DIAL_HALF_WIDTH * sideScale : besideHotbar;
        float tapeScale = Math.clamp(available / TAPE_WIDTH, 0, sideScale);
        int bottom = height - (raised ? Math.max(hotbarClearance, 32) : MARGIN);
        int subtitles = subtitleRows > 0 ? MARGIN + 40 + (subtitleRows - 1) * ROW : 0;
        int rightBottom = Math.min(bottom, height - subtitles);
        var speed = new Placement(MARGIN, bottom - TAPE_HEIGHT * tapeScale, tapeScale);
        var altitude = new Placement(width - MARGIN - TAPE_WIDTH * tapeScale, rightBottom - TAPE_HEIGHT * tapeScale, tapeScale);

        // The dial has a fixed centreline and does not follow the height of either instrument stack.
        float dialWidth = sideRoom - TAPE_WIDTH * tapeScale;
        // Keep the upper 60% clear of the dial, allowing a minimum readable size above extra health rows.
        float dialHeight = Math.min(height / 2F - hotbarClearance - 10, Math.max(52, height * 0.4F - hotbarClearance));
        float scale = Math.clamp(Math.min(dialWidth / DIAL_HALF_WIDTH, dialHeight / DIAL_HEIGHT), 0, sideScale);
        var dial = new Placement(center, height - hotbarClearance - scale * DIAL_HEIGHT, scale);
        return new FlightInstrumentLayout(dial, speed, altitude, MARGIN + effectsHeight, width);
    }

    FlightInstrumentLayout withTapeHeights(int speedHeight, int altitudeHeight) {
        return new FlightInstrumentLayout(dial, speed.tape(speedHeight), altitude.tape(altitudeHeight), systemsTop, width);
    }

    int chatBottom(int height, int chatWidth, boolean dialVisible) {
        int bottom = (int) speed.y() - GAP;
        if (dialVisible && chatWidth > dial.x() - DIAL_HALF_WIDTH * dial.scale()) {
            // Vanilla draws the background across the entire configured chat width, even for a short message.
            bottom = Math.min(bottom, (int) dial.y() - GAP);
            if (bottom < height / 2 + 18) {
                bottom = Math.min(bottom, height / 2 - 8);
            }
        }
        return bottom;
    }

    int messageHeight(int height, int chatBottom, boolean survival) {
        int creativeOffset = survival ? 0 : 14;
        int labelTop = Math.min((int) dial.y() - 13, chatBottom - 21);
        int center = height / 2;
        if (labelTop > center - 16 && labelTop < center + 22 + creativeOffset) {
            labelTop = center - 18;
        }
        return height - labelTop + creativeOffset;
    }

    int stagingBottom(int guidanceHeight) {
        int bottom = (int) speed.y() - GAP;
        if (guidanceHeight == 0) {
            return bottom;
        }
        // Keep room for the current stage even with both docking and maneuver guidance open.
        int room = bottom - FlightStagingLayout.Y;
        return bottom - Math.min(Math.round(guidanceHeight * speed.scale()) + GAP, room * 3 / 5);
    }

    Placement systems(int height) {
        float scale = fit(SYSTEMS_WIDTH, height, systemsTop, altitude.y());
        return new Placement(width - MARGIN - SYSTEMS_WIDTH * scale, systemsTop, scale);
    }

    Placement guidance(int top, int height) {
        return new Placement(MARGIN, top, fit(GUIDANCE_WIDTH, height, top, speed.y()));
    }

    private float fit(int panelWidth, int height, int top, float bottom) {
        float scale = Math.clamp((bottom - GAP - top) / height, 0, speed.scale());
        float room = dial.x() - MARGIN - GAP;
        if (top + scale * height > dial.y() - GAP) {
            room -= DIAL_HALF_WIDTH * dial.scale();
        }
        return Math.min(scale, Math.max(0, room / panelWidth));
    }
}
