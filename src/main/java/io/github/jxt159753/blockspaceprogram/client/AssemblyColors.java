package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.Arrays;

final class AssemblyColors {
    static final int RECOVERED = 0xFF5279FF;
    static final int BLUEPRINT = 0xFFE68ACB;
    static final int JOINT = 0xFFDD99FF;
    static final int SEPARATION = 0xFF52E1F2;
    static final int ERROR = 0xFFFF5A5A;
    static final int WARNING = 0xFFFFAD55;
    static final int TARGET = 0xFFFFD15C;
    static final int PLACEMENT = 0xFF6BFF8F;
    static final int NEUTRAL = 0xFFF1F5FB;

    private static final int[] SEGMENTS = {
        0xFF5279FF, 0xFFCA65E8, 0xFFA9B6CF, 0xFFE68ACB,
        0xFF7262D9, 0xFF7B9EF7, 0xFFBAA0F4, 0xFFA84FAB
    };

    private AssemblyColors() {}

    static int[] segmentColors(ShipDesign design) {
        int[] colors = new int[design.nodes().size()];
        Arrays.fill(colors, -1);
        for (int node = 0; node < colors.length; node++) {
            int[] used = new int[SEGMENTS.length];
            for (var link : design.links()) {
                int first = link.first().node(), second = link.second().node();
                int neighbor = first == node ? second : second == node ? first : -1;
                if (neighbor >= 0 && colors[neighbor] >= 0) {
                    used[colors[neighbor]]++;
                }
            }
            // Rotate the initial choice so branches can differ even when they share a parent.
            int preferred = node % SEGMENTS.length;
            int best = preferred;
            for (int offset = 1; offset < SEGMENTS.length && used[best] > 0; offset++) {
                int candidate = (preferred + offset) % SEGMENTS.length;
                if (used[candidate] < used[best]) {
                    best = candidate;
                }
            }
            colors[node] = best;
        }
        Arrays.setAll(colors, node -> SEGMENTS[colors[node]]);
        return colors;
    }
}
