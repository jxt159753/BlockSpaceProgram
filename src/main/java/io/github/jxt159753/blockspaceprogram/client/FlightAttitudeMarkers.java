package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import org.joml.Matrix4f;

/** Attitude symbols used at the projected direction and wherever the mode itself is shown. */
final class FlightAttitudeMarkers {
    static final int MANEUVER = 0xFF4FA8FF;
    static final int ALIGNED = 0xFF5BE38A;
    static final int RELATIVE = 0xFFFFAF59;

    private FlightAttitudeMarkers() {}

    static int color(AttitudeMode mode) {
        return switch (mode) {
            case PROGRADE, RETROGRADE -> 0xFFC8F040;
            case NORMAL, ANTI_NORMAL -> OrbitalMapScene.axisColor(1);
            case RADIAL_OUT, RADIAL_IN -> OrbitalMapScene.axisColor(2);
            case MANEUVER -> MANEUVER;
            case TARGET_RETROGRADE -> RELATIVE;
            case POINT_AT_TARGET, ALIGN_DOCKING_PORT -> 0xFFF48FE2;
            default -> FlightInstrumentReadouts.MAIN;
        };
    }

    static void draw(VertexConsumer vertices, Matrix4f matrix, AttitudeMode mode, double x, double y, int color) {
        switch (mode) {
            case PROGRADE -> {
                ring(vertices, matrix, x, y, 4, color);
                line(vertices, matrix, x, y - 7, x, y - 4, color);
                line(vertices, matrix, x - 7, y, x - 4, y, color);
                line(vertices, matrix, x + 4, y, x + 7, y, color);
            }
            case RETROGRADE, TARGET_RETROGRADE -> {
                ring(vertices, matrix, x, y, 4, color);
                line(vertices, matrix, x - 2, y - 2, x + 2, y + 2, color);
                line(vertices, matrix, x + 2, y - 2, x - 2, y + 2, color);
            }
            case NORMAL, ANTI_NORMAL -> normal(vertices, matrix, x, y, mode == AttitudeMode.ANTI_NORMAL, color);
            case RADIAL_OUT, RADIAL_IN -> radial(vertices, matrix, x, y, mode == AttitudeMode.RADIAL_IN, color);
            case MANEUVER -> {
                ring(vertices, matrix, x, y, 5, color);
                for (int i = 0; i < 3; i++) {
                    double angle = i * Math.TAU / 3 - Math.PI / 2;
                    double dx = Math.cos(angle);
                    double dy = Math.sin(angle);
                    double tipX = x + dx;
                    double tipY = y + dy;
                    quad(vertices, matrix, tipX, tipY, x + 3.8 * dx - 1.1 * dy, y + 3.8 * dy + 1.1 * dx,
                            x + 3.8 * dx + 1.1 * dy, y + 3.8 * dy - 1.1 * dx, tipX, tipY, color, color);
                }
            }
            case POINT_AT_TARGET -> {
                quad(vertices, matrix, x - 3.5, y, x, y + 3.5, x + 3.5, y, x, y - 3.5, color, color);
                polygon(vertices, matrix, x, y, 3.5, 4, -Math.PI / 2, color, color & 0xFFFFFF);
            }
            case ALIGN_DOCKING_PORT -> {
                ring(vertices, matrix, x, y, 4, color);
                cross(vertices, matrix, x, y, 2, color);
            }
            case MANUAL -> {
                line(vertices, matrix, x - 3, y + 3, x + 3, y - 3, color);
                line(vertices, matrix, x - 1, y - 3, x + 3, y - 3, color);
                line(vertices, matrix, x + 3, y - 3, x + 3, y + 1, color);
            }
            case KILL_ROTATION -> {
                ring(vertices, matrix, x, y, 4, color);
                line(vertices, matrix, x - 2, y, x + 2, y, color);
            }
            case HOLD -> cross(vertices, matrix, x, y, 4, color);
        }
    }

    private static void normal(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean opposite, int color) {
        double radius = 9 / Math.sqrt(3);
        for (int i = 0; i < 3; i++) {
            double angle = -Math.PI / 2 + i * Math.TAU / 3;
            double next = angle + Math.TAU / 3;
            double ax = x + radius * Math.cos(angle);
            double ay = y + radius * Math.sin(angle);
            line(vertices, matrix, ax, ay, x + radius * Math.cos(next), y + radius * Math.sin(next), color);
            if (opposite) {
                double stroke = angle + Math.toRadians(65);
                line(vertices, matrix, ax, ay, ax + 3 * Math.cos(stroke), ay + 3 * Math.sin(stroke), color);
            }
        }
        if (!opposite) {
            quad(vertices, matrix, x - 1, y - 1, x - 1, y + 1, x + 1, y + 1, x + 1, y - 1, color, color);
        }
    }

    private static void radial(VertexConsumer vertices, Matrix4f matrix, double x, double y, boolean inward, int color) {
        ring(vertices, matrix, x, y, 4, color);
        double start = inward ? 1 : 4;
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI / 4 + i * Math.PI / 2;
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            line(vertices, matrix, x + start * dx, y + start * dy, x + (start + 3) * dx, y + (start + 3) * dy, color);
        }
    }

    static void boresight(VertexConsumer vertices, Matrix4f matrix, int x, int y) {
        // Outline both wings so the boresight stays visible against the horizon.
        int outline = 0xB0080E12;
        int amber = FlightInstrumentReadouts.AMBER;
        for (int sign = -1; sign <= 1; sign += 2) {
            int wing = sign < 0 ? x - 15 : x + 6;
            int tip = sign < 0 ? x - 7 : x + 6;
            rect(vertices, matrix, wing - 1, y - 1, wing + 10, y + 2, outline);
            rect(vertices, matrix, tip - 1, y + 2, tip + 2, y + 4, outline);
            rect(vertices, matrix, wing, y, wing + 9, y + 1, amber);
            rect(vertices, matrix, tip, y + 1, tip + 1, y + 3, amber);
        }
        rect(vertices, matrix, x - 1, y - 1, x + 1, y + 1, amber);
    }

    static void rect(VertexConsumer vertices, Matrix4f matrix, int left, int top, int right, int bottom, int color) {
        quad(vertices, matrix, left, top, left, bottom, right, bottom, right, top, color, color);
    }

    static void rollIndex(VertexConsumer vertices, Matrix4f matrix, int radius) {
        // Point out at the fixed scale. The dark outline separates the index from overlapping flight symbols.
        int outline = 0xFF0B1216;
        int ivory = 0xFFFFF8DD;
        quad(vertices, matrix, 0, -radius - 5, -3.5, -radius + 0.5, 3.5, -radius + 0.5, 0, -radius - 5, outline, outline);
        quad(vertices, matrix, 0, -radius - 4.5, -2.5, -radius, 2.5, -radius, 0, -radius - 4.5, ivory, ivory);
    }

    static void cross(VertexConsumer vertices, Matrix4f matrix, double x, double y, double radius, int color) {
        line(vertices, matrix, x - radius, y, x + radius, y, color);
        line(vertices, matrix, x, y - radius, x, y + radius, color);
    }

    static void ring(VertexConsumer vertices, Matrix4f matrix, double x, double y, double radius, int color) {
        int clear = color & 0xFFFFFF;
        polygon(vertices, matrix, x, y, radius - 0.5, 32, 0, clear, color);
        polygon(vertices, matrix, x, y, radius + 0.5, 32, 0, color, clear);
    }

    private static void polygon(VertexConsumer vertices, Matrix4f matrix, double x, double y, double radius,
            int sides, double start, int inner, int outer) {
        for (int i = 0; i < sides; i++) {
            double angle = start + i * Math.TAU / sides;
            double next = angle + Math.TAU / sides;
            double ax = Math.cos(angle);
            double ay = Math.sin(angle);
            double bx = Math.cos(next);
            double by = Math.sin(next);
            double in = radius - 0.5;
            double out = radius + 0.5;
            quad(vertices, matrix, x + in * ax, y + in * ay, x + in * bx, y + in * by,
                    x + out * bx, y + out * by, x + out * ax, y + out * ay, inner, outer);
        }
    }

    static void line(VertexConsumer vertices, Matrix4f matrix, double ax, double ay, double bx, double by, int color) {
        double length = Math.hypot(bx - ax, by - ay);
        double nx = (by - ay) / length;
        double ny = (ax - bx) / length;
        int clear = color & 0xFFFFFF;
        quad(vertices, matrix, ax, ay, bx, by, bx + nx, by + ny, ax + nx, ay + ny, color, clear);
        quad(vertices, matrix, ax - nx, ay - ny, bx - nx, by - ny, bx, by, ax, ay, clear, color);
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix, double ax, double ay, double bx, double by,
            double cx, double cy, double dx, double dy, int near, int far) {
        vertices.addVertex(matrix, (float) ax, (float) ay, 0).setColor(near);
        vertices.addVertex(matrix, (float) bx, (float) by, 0).setColor(near);
        vertices.addVertex(matrix, (float) cx, (float) cy, 0).setColor(far);
        vertices.addVertex(matrix, (float) dx, (float) dy, 0).setColor(far);
    }
}
