package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

final class RadialWheel {
    static final int ACTIVE = 0xF0326379;
    static final int INACTIVE = 0xD51C262F;
    private static final double TOP = -Math.PI / 2;
    private static final double HALF_GAP = 0.022;

    private RadialWheel() {}

    static float scale(int width, int height) {
        return Math.min(1.0F, Math.min(width, height) / 264.0F);
    }

    static double angle(int index, int count) {
        return TOP + Math.TAU * index / count;
    }

    static int sector(double x, double y, int count) {
        double step = Math.TAU / count;
        return Math.floorMod((int) Math.floor((Math.atan2(y, x) - TOP) / step + 0.5), count);
    }

    static void fillSector(VertexConsumer vertices, Matrix4f matrix, double inner, double outer, int index,
            int count, int color) {
        double step = Math.TAU / count;
        double start = TOP + step * (index - 0.5) + HALF_GAP;
        strip(vertices, matrix, inner, outer, start, step - 2 * HALF_GAP, 16, color);
    }

    static void outlineSector(VertexConsumer vertices, Matrix4f matrix, double inner, double outer, int index,
            int count, int color) {
        double step = Math.TAU / count;
        double start = TOP + step * (index - 0.5) + HALF_GAP;
        double sweep = step - 2 * HALF_GAP;
        double edge = 2 / (inner + outer);
        strip(vertices, matrix, inner, inner + 1, start, sweep, 16, color);
        strip(vertices, matrix, outer - 1, outer, start, sweep, 16, color);
        strip(vertices, matrix, inner + 1, outer - 1, start, edge, 1, color);
        strip(vertices, matrix, inner + 1, outer - 1, start + sweep - edge, edge, 1, color);
    }

    private static void strip(VertexConsumer vertices, Matrix4f matrix, double inner, double outer, double start,
            double sweep, int sides, int color) {
        double segment = sweep / sides;
        for (int i = 0; i < sides; i++) {
            double a = start + i * segment;
            double b = a + segment;
            vertex(vertices, matrix, inner, a, color);
            vertex(vertices, matrix, inner, b, color);
            vertex(vertices, matrix, outer, b, color);
            vertex(vertices, matrix, outer, a, color);
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, double radius, double angle, int color) {
        vertices.addVertex(matrix, (float) (Math.cos(angle) * radius), (float) (Math.sin(angle) * radius), 0).setColor(color);
    }
}
