package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.ParachuteAnimation.Frame;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Geometry in the canopy's frame, shared by the mesh and the spacing calculation. */
final class ParachuteShape {
    static final double TETHER_LENGTH = 1.6;
    static final int SIDES = 24;
    static final int BANDS = 5;
    private static final double CROWN = 0.4;
    private static final double CLEARANCE = 1.03;
    private static final Band[] PROFILE = new Band[BANDS + 1];

    static {
        for (int band = 0; band <= BANDS; band++) {
            double t = (double) band / BANDS;
            double latitude = t * Math.PI / 2;
            double tubeRadius = Math.sin(Math.min(1, t / CROWN) * Math.PI / 2)
                    * (1 - 0.62 * ParachuteAnimation.smooth((t - CROWN) / (1 - CROWN)));
            PROFILE[band] = new Band(Math.sin(latitude), Math.cos(latitude), tubeRadius, 1 - Math.pow(t, 1.4), t * t * t);
        }
    }

    private ParachuteShape() {}

    static double rimWave(Frame frame, double angle) {
        return ParachuteAnimation.RIM_WAVE * Math.sin(frame.waves() * (angle - frame.rimPhase())) * frame.fullness();
    }

    static void position(Frame frame, Vector3dc radial, double rimWave, int band, Vector3d out) {
        var profile = PROFILE[band];
        double run = ParachuteAnimation.lerp(profile.tubeRadius(), profile.domeRadius(), frame.fullness());
        double rise = ParachuteAnimation.lerp(profile.tubeHeight(), profile.domeHeight(), frame.fullness());
        out.set(frame.rim()).fma(frame.radius() * run * (1 + rimWave * profile.rippleWeight()), radial)
                .fma(frame.height() * rise, frame.axis());
    }

    static double textureRadius(int band) {
        return 0.46 * PROFILE[band].domeRadius();
    }

    static double fanExtension(double largestRadius, double mountSpacing, int count) {
        double separation = 2 * Math.sin(ParachuteAnimation.SPREAD_ANGLE) * Math.sin(Math.PI / Math.min(count, 6));
        double span = 2 * largestRadius * 1.18;
        return Math.max(0, (span - mountSpacing) / separation - TETHER_LENGTH * largestRadius);
    }

    static double clearanceScale(Frame first, Frame second) {
        var direction = second.center().sub(first.center());
        double distance = direction.length();
        if (distance < 1e-8) {
            return 0;
        }
        direction.div(distance);

        // Project the cloth bounds onto the line between their centers. Scaling about those centers
        // preserves a separating plane even during a turn or while the two sizes are changing.
        double required = projectedExtent(first, direction) + projectedExtent(second, direction);
        return Math.min(1, distance / (CLEARANCE * required));
    }

    private static double projectedExtent(Frame frame, Vector3dc direction) {
        double along = Math.abs(frame.axis().dot(direction));
        double across = Math.sqrt(Math.max(0, 1 - along * along));
        return frame.height() * 0.5 * along + frame.radius() * (1 + ParachuteAnimation.RIM_WAVE) * across;
    }

    private record Band(double domeRadius, double domeHeight, double tubeRadius, double tubeHeight, double rippleWeight) {}
}
