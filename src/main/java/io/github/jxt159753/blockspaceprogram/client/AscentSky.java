package io.github.jxt159753.blockspaceprogram.client;

/** Height-dependent sky and terrain transitions, in blocks above the profile's sea level. */
public final class AscentSky {
    // The vanilla cloud geometry is four blocks thick.
    private static final double CLOUD_THICKNESS = 4;
    private static final double STANDARD_AIR_DENSITY = 1.225;

    private AscentSky() {}

    static float globeOpacity(double altitude, double viewDistance, double cloudAltitude, boolean hasAtmosphere) {
        if (!hasAtmosphere) return 1;
        // At shallow angles the horizon is already outside the loaded terrain near the cloud deck.
        double horizonDistance = cloudAltitude > 0 ? Math.min(viewDistance, 1.5 * cloudAltitude) : viewDistance;
        return smooth((altitude / horizonDistance - 0.25) / 2.5);
    }

    static float nadirOpacity(double altitude, double viewDistance, boolean hasAtmosphere) {
        return hasAtmosphere ? smooth(altitude / viewDistance - 0.25) : 1;
    }

    static float horizonY(double radiusRatio) {
        return (float) -Math.sqrt(1 - radiusRatio * radiusRatio);
    }

    static float atmosphericDensity(double relativeDensity, double seaLevelDensity) {
        // Keep a dense atmosphere opaque at ground level while preserving its falloff with height.
        return (float) Math.sqrt(relativeDensity * Math.min(1, seaLevelDensity / STANDARD_AIR_DENSITY));
    }

    static float skyDensity(float density, float globeOpacity) {
        return density * (1 - globeOpacity * (1 - smooth(density / 0.5)));
    }

    static float cloudOpacity(double altitude, double cloudAltitude, double viewDistance, double atmosphereTop) {
        if (!Double.isFinite(cloudAltitude) || atmosphereTop <= 0) return 0;
        double span = Math.min(viewDistance, Math.max(16, cloudAltitude));
        // Close to a cloud face, a few blocks of travel can move it across the whole view.
        double end = Math.min(cloudAltitude + span / 6, atmosphereTop * 0.95);
        double start = Math.min(cloudAltitude - 0.75 * span, end - Math.min(span, atmosphereTop * 0.25));
        return 1 - smooth((altitude - start) / (end - start));
    }

    static float weatherWeight(double heightAboveCloudBase) {
        return 1 - smooth(heightAboveCloudBase / CLOUD_THICKNESS);
    }

    public static float precipitationWeight(double heightAboveCloudBase) {
        return 1 - smooth(1 + heightAboveCloudBase / CLOUD_THICKNESS);
    }

    static float precipitationSpeedWeight(double speed) {
        // Shifting the column ends by whole blocks also shifts the vanilla texture phase.
        return 1 - smooth((speed - 10) / 20);
    }

    public static float fogOffset(double altitude, double viewDistance, double atmosphereTop) {
        // A vanilla cylinder uses max(horizontal, vertical) distance. Move both fog planes
        // beyond the ground below the camera, then beyond the far clip plane at the top.
        return (float) (Math.max(0, altitude) * smooth(altitude / viewDistance)
                + 4 * viewDistance * smooth(altitude / atmosphereTop));
    }

    static float fogColorWeight(double altitude, double atmosphereTop) {
        return 1 - smooth(altitude / atmosphereTop);
    }

    private static float smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return (float) (t * t * (3 - 2 * t));
    }
}
