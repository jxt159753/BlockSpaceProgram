package io.github.jxt159753.blockspaceprogram.client;

record FlightInstrumentLayout(float x, float y, float scale) {
    static final int WIDTH = 136;
    static final int CHAT_INPUT_HEIGHT = 14;
    private static final int MARGIN = 8;
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int STATUS_CLEARANCE = 52;

    static FlightInstrumentLayout place(int width, int height, int subtitleRows, int panelHeight) {
        int right = width - MARGIN;
        int clearance = MARGIN;
        if (right - WIDTH < width / 2 + HOTBAR_HALF_WIDTH) {
            clearance = STATUS_CLEARANCE;
        }
        if (subtitleRows > 0) {
            // Vanilla places the first subtitle 40 px above the bottom and stacks them at 10 px intervals.
            clearance = Math.max(clearance, MARGIN + 40 + (subtitleRows - 1) * 10);
        }
        int bottom = Math.max(MARGIN, height - clearance);
        float scale = Math.min(1, Math.min((right - MARGIN) / (float) WIDTH, (bottom - MARGIN) / (float) panelHeight));
        scale = Math.max(0, scale);
        return new FlightInstrumentLayout(right - WIDTH * scale, bottom - panelHeight * scale, scale);
    }
}
