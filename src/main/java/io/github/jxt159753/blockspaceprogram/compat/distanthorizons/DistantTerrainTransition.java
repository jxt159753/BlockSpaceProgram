package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

final class DistantTerrainTransition {
    static final double EDGE_START = 0.70;
    static final double EDGE_END = 0.95;
    private static final double EARTH_RADIUS = 6_371_000;
    // Positive ratios below this trigger DH's corrective config listener.
    private static final int MIN_CURVATURE = 50;
    private static final int THIN_FOG_COLOR = 40;
    private static final int FULL_FOG_COLOR = 64;

    private DistantTerrainTransition() {}

    static int curvatureRatio(double radius, int maximum) {
        long ratio = Math.round(EARTH_RADIUS / radius);
        return ratio >= MIN_CURVATURE && ratio <= maximum ? (int) ratio : 0;
    }

    static float fogThicknessWeight(int brightest) {
        return Math.clamp((float) (brightest - THIN_FOG_COLOR) / (FULL_FOG_COLOR - THIN_FOG_COLOR), 0, 1);
    }

    static float fade(double altitude, int distance, double radius, double atmosphereTop) {
        // Reach the BSP sky before the last tenth of the atmosphere.
        double ceiling = atmosphereTop > 0 ? atmosphereTop * 0.90 : radius * 0.10;
        double end = Math.min(distance * 1.25, ceiling);
        return smoothstep(end * 0.55, end, altitude);
    }

    static float horizonY(double radius, double altitude) {
        double ratio = radius / (radius + Math.max(altitude, 0));
        return (float) -Math.sqrt(1 - ratio * ratio);
    }

    static float edgeWeight(double horizontalDistance, int lodDistance) {
        return smoothstep(EDGE_START * lodDistance, EDGE_END * lodDistance, horizontalDistance);
    }

    // Iris 1.8.14-beta.1 rebuilds the LOD projection with the event's unclamped clip planes.
    static Matrix4f irisClipToWorld(Matrix4fc projection, Matrix4fc modelView, float nearClip, float farClip) {
        return new Matrix4f().setPerspective(projection.perspectiveFov(), projection.m11() / projection.m00(),
                nearClip, farClip).mul(modelView).invert();
    }

    private static float smoothstep(double start, double end, double value) {
        double progress = Math.clamp((value - start) / (end - start), 0, 1);
        return (float) (progress * progress * (3 - 2 * progress));
    }
}
