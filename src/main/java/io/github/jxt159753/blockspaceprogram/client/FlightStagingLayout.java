package io.github.jxt159753.blockspaceprogram.client;

record FlightStagingLayout(int height, int shown) {
    static final int X = 8;
    static final int Y = 20;
    static final int WIDTH = 104;
    static final int HEADER_HEIGHT = 14;
    static final int ACTION_HEIGHT = 13;
    static final int READOUT_HEIGHT = 9;
    private static final int CHAT_BOTTOM_MARGIN = 40;
    private static final int FOOTER_HEIGHT = 11;
    private static final int BOTTOM_PADDING = 3;
    private static final int MAX_SHOWN_STAGES = 4;

    static FlightStagingLayout place(int guiWidth, int guiHeight, int chatHeight, int header, int[] rows) {
        int available = guiHeight - CHAT_BOTTOM_MARGIN - chatHeight - Y;
        if (guiWidth < WIDTH + 2 * X || rows.length == 0) {
            return new FlightStagingLayout(0, 0);
        }
        int shown = 0;
        int used = header + BOTTOM_PADDING;
        while (shown < Math.min(MAX_SHOWN_STAGES, rows.length)) {
            int footer = shown + 1 < rows.length ? FOOTER_HEIGHT : 0;
            if (used + rows[shown] + footer > available) {
                break;
            }
            used += rows[shown++];
        }
        int height = used + (shown < rows.length ? FOOTER_HEIGHT : 0);
        return height <= available ? new FlightStagingLayout(height, shown) : new FlightStagingLayout(0, 0);
    }
}
