package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import org.joml.Matrix4f;

final class FlightAttitudeMarkers {
    private static final int VELOCITY_COLOR = 0xFFC8F040;
    private static final int NORMAL_COLOR = OrbitalMapScene.axisColor(1);
    private static final int RADIAL_COLOR = OrbitalMapScene.axisColor(2);
    static final int MANEUVER_COLOR = 0xFF4FA8FF;
    static final int RELATIVE_VELOCITY_COLOR = 0xFFFFAF59;
    private static final int TARGET_COLOR = 0xFFF48FE2;
    static final int ALIGNED_COLOR = 0xFF5BE38A;

    private FlightAttitudeMarkers() {}

    static void draw(VertexConsumer vertices, Matrix4f matrix, AttitudeMode mode, double x, double y,
            boolean enabled, boolean aligned) {
        int color = enabled ? switch (mode) {
            case PROGRADE, RETROGRADE -> VELOCITY_COLOR;
            case NORMAL, ANTI_NORMAL -> NORMAL_COLOR;
            case RADIAL_OUT, RADIAL_IN -> RADIAL_COLOR;
            case MANEUVER -> aligned ? ALIGNED_COLOR : MANEUVER_COLOR;
            case TARGET_RETROGRADE -> RELATIVE_VELOCITY_COLOR;
            case POINT_AT_TARGET, ALIGN_DOCKING_PORT -> TARGET_COLOR;
            default -> 0xFFE1EDF4;
        } : 0xFF989DA2;
        switch (mode) {
            case PROGRADE -> drawPrograde(vertices, matrix, x, y, color);
            case RETROGRADE, TARGET_RETROGRADE -> drawRetrograde(vertices, matrix, x, y, color);
            case NORMAL, ANTI_NORMAL -> drawNormal(vertices, matrix, x, y, mode == AttitudeMode.ANTI_NORMAL, color);
            case RADIAL_OUT, RADIAL_IN -> drawRadial(vertices, matrix, x, y, mode == AttitudeMode.RADIAL_IN, color);
            case MANEUVER -> drawManeuver(vertices, matrix, x, y, color);
            case POINT_AT_TARGET -> quad(vertices, matrix, x, y - 4, x - 4, y, x, y + 4, x + 4, y, color);
            case ALIGN_DOCKING_PORT -> {
                bracket(vertices, matrix, x - 3, y, 1, color);
                bracket(vertices, matrix, x + 3, y, -1, color);
            }
            case MANUAL -> {
                rect(vertices, matrix, x - 5, y - 0.5, x - 2, y + 0.5, color);
                rect(vertices, matrix, x + 2, y - 0.5, x + 5, y + 0.5, color);
                rect(vertices, matrix, x - 0.5, y - 5, x + 0.5, y - 2, color);
                rect(vertices, matrix, x - 0.5, y + 2, x + 0.5, y + 5, color);
            }
            case KILL_ROTATION -> {
                ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
                stroke(vertices, matrix, x - 3, y + 3, -Math.PI / 4, 6 * Math.sqrt(2), color);
            }
            case HOLD -> {
                bracket(vertices, matrix, x - 4, y, 1, color);
                bracket(vertices, matrix, x + 4, y, -1, color);
                rect(vertices, matrix, x - 1, y - 1, x + 1, y + 1, color);
            }
        }
    }

    private static void bracket(VertexConsumer vertices, Matrix4f matrix, double x, double y, int inward, int color) {
        rect(vertices, matrix, x - 0.5, y - 4, x + 0.5, y + 4, color);
        double left = x + (inward < 0 ? -2.5 : 0.5);
        rect(vertices, matrix, left, y - 4, left + 2, y - 3, color);
        rect(vertices, matrix, left, y + 3, left + 2, y + 4, color);
    }

    private static void drawNormal(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean opposite, int color) {
        double radius = 9 / Math.sqrt(3);
        double top = -Math.PI / 2;
        ring(vertices, matrix, x, y, radius - 1, radius + 1, 3, top, color);
        if (!opposite) {
            rect(vertices, matrix, x - 1, y - 1, x + 1, y + 1, color);
            return;
        }
        for (int i = 0; i < 3; i++) {
            double angle = top + i * Math.TAU / 3;
            // Angle the 3 px strokes outward to keep their tips within 7.5 px of the center.
            stroke(vertices, matrix, x + radius * Math.cos(angle), y + radius * Math.sin(angle),
                    angle + Math.toRadians(65), 3, color);
        }
    }

    private static void drawRadial(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean inward, int color) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
        double start = inward ? 1 : 4;
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI / 4 + i * Math.PI / 2;
            stroke(vertices, matrix, x + start * Math.cos(angle), y + start * Math.sin(angle), angle, 3, color);
        }
    }

    private static void stroke(VertexConsumer vertices, Matrix4f matrix, double x, double y, double angle,
            double length, int color) {
        double dx = Math.cos(angle);
        double dy = Math.sin(angle);
        double endX = x + length * dx;
        double endY = y + length * dy;
        double halfX = dy / 2;
        double halfY = dx / 2;
        quad(vertices, matrix, x + halfX, y - halfY, x - halfX, y + halfY,
                endX - halfX, endY + halfY, endX + halfX, endY - halfY, color);
    }

    static void drawPrograde(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
        rect(vertices, matrix, x - 0.5, y - 7.5, x + 0.5, y - 4.4, color);
        rect(vertices, matrix, x - 7.5, y - 0.5, x - 4.4, y + 0.5, color);
        rect(vertices, matrix, x + 4.4, y - 0.5, x + 7.5, y + 0.5, color);
    }

    private static void drawRetrograde(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 3.5, 4.5, 24, color);
        // Two 1 px diagonals inside the ring.
        quad(vertices, matrix, x - 2.4, y - 1.7, x + 1.7, y + 2.4, x + 2.4, y + 1.7, x - 1.7, y - 2.4, color);
        quad(vertices, matrix, x - 2.4, y + 1.7, x - 1.7, y + 2.4, x + 2.4, y - 1.7, x + 1.7, y - 2.4, color);
    }

    private static void drawManeuver(VertexConsumer vertices, Matrix4f matrix, double x, double y, int color) {
        ring(vertices, matrix, x, y, 4.5, 5.5, 24, color);
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.TAU / 3 - Math.PI / 2;
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            double tipX = x + dx;
            double tipY = y + dy;
            quad(vertices, matrix, tipX, tipY, x + 3.8 * dx - 1.1 * dy, y + 3.8 * dy + 1.1 * dx,
                    x + 3.8 * dx + 1.1 * dy, y + 3.8 * dy - 1.1 * dx, tipX, tipY, color);
        }
    }

    static void ring(VertexConsumer vertices, Matrix4f matrix, double x, double y, double inner, double outer,
            int sides, int color) {
        ring(vertices, matrix, x, y, inner, outer, sides, 0, color);
    }

    private static void ring(VertexConsumer vertices, Matrix4f matrix, double x, double y, double inner, double outer,
            int sides, double start, int color) {
        double cos = Math.cos(start);
        double sin = Math.sin(start);
        for (int i = 1; i <= sides; i++) {
            double angle = start + i * Math.TAU / sides;
            double nextCos = Math.cos(angle);
            double nextSin = Math.sin(angle);
            quad(vertices, matrix, x + inner * cos, y + inner * sin, x + inner * nextCos, y + inner * nextSin,
                    x + outer * nextCos, y + outer * nextSin, x + outer * cos, y + outer * sin, color);
            cos = nextCos;
            sin = nextSin;
        }
    }

    static void rect(VertexConsumer vertices, Matrix4f matrix, double left, double top, double right,
            double bottom, int color) {
        quad(vertices, matrix, left, top, left, bottom, right, bottom, right, top, color);
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix, double ax, double ay, double bx, double by,
            double cx, double cy, double dx, double dy, int color) {
        vertices.addVertex(matrix, (float) ax, (float) ay, 0).setColor(color);
        vertices.addVertex(matrix, (float) bx, (float) by, 0).setColor(color);
        vertices.addVertex(matrix, (float) cx, (float) cy, 0).setColor(color);
        vertices.addVertex(matrix, (float) dx, (float) dy, 0).setColor(color);
    }
}
