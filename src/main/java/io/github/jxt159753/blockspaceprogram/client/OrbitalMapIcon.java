package io.github.jxt159753.blockspaceprogram.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

/** Small pixel silhouettes shared by the view controls, instrument headings and map. */
enum OrbitalMapIcon {
    SYSTEM(
            "   ###   ",
            " ##   ## ",
            " #     # ",
            "#  ###  #",
            "#  ###  #",
            "#  ###  #",
            " #    ###",
            " ##   ###",
            "   ###   "),
    SHIP(
            "    #    ",
            "   ###   ",
            "   ###   ",
            "  #####  ",
            "  #####  ",
            " ### ### ",
            " ##   ## ",
            "#       #",
            "         "),
    PLANET(
            "       ##",
            "   ###   ",
            "  #### ##",
            " #### ## ",
            " ### ### ",
            " ## #### ",
            "## ####  ",
            "   ###   ",
            "##       "),
    TARGET(
            "    #    ",
            "  #####  ",
            " #     # ",
            " #     # ",
            "##  #  ##",
            " #     # ",
            " #     # ",
            "  #####  ",
            "    #    "),
    NODE(
            "    #    ",
            "   # #   ",
            "  #   #  ",
            " #  #  # ",
            "#  ###  #",
            " #  #  # ",
            "  #   #  ",
            "   # #   ",
            "    #    "),
    CLOCK(
            "   ###   ",
            " ##   ## ",
            " #  #  # ",
            "#   #   #",
            "#   ##  #",
            "#     # #",
            " #     # ",
            " ##   ## ",
            "   ###   "),
    WARP(
            "         ",
            " #   #   ",
            " ##  ##  ",
            " ### ### ",
            " ########",
            " ### ### ",
            " ##  ##  ",
            " #   #   ",
            "         ");

    private final String[] rows;

    OrbitalMapIcon(String... rows) {
        this.rows = rows;
    }

    void draw(GuiGraphics graphics, int x, int y, int color) {
        var vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        var pose = graphics.pose().last().pose();
        for (int row = 0; row < rows.length; row++) {
            String pixels = rows[row];
            for (int start = pixels.indexOf('#'); start >= 0; ) {
                int end = pixels.indexOf(' ', start);
                if (end < 0) end = pixels.length();
                FlightAttitudeMarkers.rect(vertices, pose, x + start, y + row, x + end, y + row + 1, color);
                start = pixels.indexOf('#', end);
            }
        }
    }
}
