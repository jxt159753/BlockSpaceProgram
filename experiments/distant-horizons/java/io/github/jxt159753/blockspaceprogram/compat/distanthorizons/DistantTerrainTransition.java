package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

final class DistantTerrainTransition {
    private static final double EARTH_RADIUS = 6_371_000;
    // Positive ratios below this trigger DH's corrective config listener.
    private static final int MIN_CURVATURE = 50;

    private DistantTerrainTransition() {}

    static int curvatureRatio(double radius, int maximum) {
        long ratio = Math.round(EARTH_RADIUS / radius);
        return ratio >= MIN_CURVATURE && ratio <= maximum ? (int) ratio : 0;
    }

    static float fade(double altitude, int distance, double radius, double atmosphereTop) {
        // Airless worlds have no atmosphere top to use as a cutoff.
        double ceiling = atmosphereTop > 0 ? atmosphereTop * 0.95 : radius * 0.10;
        double end = Math.min(distance * 1.25, ceiling);
        double progress = Math.clamp(2 * altitude / end - 1, 0, 1);
        return (float) (progress * progress * (3 - 2 * progress));
    }
}
