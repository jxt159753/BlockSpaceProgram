package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

final class DistantTerrainTransition {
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
        double start = end * 0.55;
        double progress = Math.clamp((altitude - start) / (end - start), 0, 1);
        return (float) (progress * progress * (3 - 2 * progress));
    }
}
