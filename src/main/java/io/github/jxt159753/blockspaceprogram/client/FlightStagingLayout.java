package io.github.jxt159753.blockspaceprogram.client;

record FlightStagingLayout(int height, int shown, float scale) {
    static final int X = FlightInstrumentLayout.MARGIN;
    static final int Y = 20;
    static final int WIDTH = 104;
    static final int HEADER_HEIGHT = 14;
    static final int ACTION_HEIGHT = 13;
    static final int READOUT_HEIGHT = 9;
    private static final int FOOTER_HEIGHT = 11;
    private static final int BOTTOM_PADDING = 3;
    private static final int MAX_SHOWN_STAGES = 4;

    static FlightStagingLayout place(int guiWidth, int bottom, int header, int[] rows) {
        int available = bottom - Y;
        if (guiWidth < WIDTH + 2 * X || rows.length == 0 || available <= 0) {
            return new FlightStagingLayout(0, 0, 0);
        }
        int shown = 0;
        int used = header + BOTTOM_PADDING;
        int first = used + rows[0] + (rows.length > 1 ? FOOTER_HEIGHT : 0);
        if (first > available) {
            return new FlightStagingLayout(first, 1, available / (float) first);
        }
        while (shown < Math.min(MAX_SHOWN_STAGES, rows.length)) {
            int footer = shown + 1 < rows.length ? FOOTER_HEIGHT : 0;
            if (used + rows[shown] + footer > available) {
                break;
            }
            used += rows[shown++];
        }
        int height = used + (shown < rows.length ? FOOTER_HEIGHT : 0);
        return new FlightStagingLayout(height, shown, 1);
    }
}
