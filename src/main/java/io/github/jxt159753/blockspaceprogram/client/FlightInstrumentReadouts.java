package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import java.util.Locale;
import org.joml.Vector3dc;

final class FlightInstrumentReadouts {
    static final int MAIN = 0xFFF2F3EC;
    static final int MUTED = 0xFFC2D1D3;
    static final int INACTIVE = 0xFF52636C;
    static final int WARNING = 0xFFFF796A;
    static final int AMBER = 0xFFFFC36A;
    static final int ORANGE = 0xFFFF995E;
    static final int GREEN = 0xFF91DA94;
    static final int ELECTRIC = 0xFF7ED9CB;

    private FlightInstrumentReadouts() {}

    private static final String[] BEARINGS = {
            "north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"
    };

    static String bearing(double east, double south) {
        int octant = (int) Math.round(Math.atan2(east, -south) * 4 / Math.PI);
        return BEARINGS[Math.floorMod(octant, BEARINGS.length)];
    }

    static double ignitionHeight(double verticalSpeed, double thrustToWeight, double gravity) {
        if (Double.isNaN(thrustToWeight)) return Double.NaN;
        double deceleration = thrustToWeight * gravity - gravity;
        return deceleration > 0 ? verticalSpeed * verticalSpeed / (2 * deceleration) : Double.POSITIVE_INFINITY;
    }

    static String speed(double metersPerSecond) {
        return rounded(metersPerSecond);
    }

    static String rounded(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%,d", Math.round(value)) : "—";
    }

    static String burnDuration(double seconds) {
        long total = Math.round(seconds);
        long minutes = total / 60;
        return minutes < 60 ? String.format(Locale.ROOT, "%d:%02d", minutes, total % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", minutes / 60, minutes % 60, total % 60);
    }

    static String thrustToWeight(double ratio) {
        return Double.isFinite(ratio) ? String.format(Locale.ROOT, "%.2f", ratio) : "—";
    }

    static Distance distance(double meters) {
        if (!Double.isFinite(meters)) {
            return new Distance("—", false);
        }
        return Math.abs(meters) < 10_000 ? new Distance(Long.toString(Math.round(meters)), false)
                : new Distance(decimal(meters / 1_000), true);
    }

    static String verticalSpeed(double metersPerSecond) {
        if (!Double.isFinite(metersPerSecond)) {
            return "—";
        }
        return (metersPerSecond < 0 ? "↓" : "↑") + speed(Math.abs(metersPerSecond));
    }

    static String heading(double degrees) {
        return String.format(Locale.ROOT, "%03d°", Math.floorMod(Math.round(degrees), 360));
    }

    static String signedAngle(double degrees) {
        long rounded = Math.round(Math.abs(degrees));
        return (degrees < 0 && rounded != 0 ? "−" : "+") + rounded + "°";
    }

    static String inclination(double radians) {
        return decimal(Math.toDegrees(radians));
    }

    static String apsisCountdown(double seconds) {
        long time = (long) seconds;
        if (time < 3600) {
            return String.format(Locale.ROOT, "T−%d:%02d", time / 60, time % 60);
        }
        String withinDay = String.format(Locale.ROOT, "%d:%02d:%02d", time / 3600 % 24, time / 60 % 60, time % 60);
        return time < 86_400 ? "T−" + withinDay : "T−" + time / 86_400 + "d " + withinDay;
    }

    static double heightAboveGround(double originY, Vector3dc lower, Vector3dc upper, Vector3dc localUp, double groundY) {
        // A linear function attains its minimum on a box at the corner opposite the world up vector.
        double minX = localUp.x() >= 0 ? lower.x() : upper.x();
        double minY = localUp.y() >= 0 ? lower.y() : upper.y();
        double minZ = localUp.z() >= 0 ? lower.z() : upper.z();
        return originY + localUp.dot(minX, minY, minZ) - groundY;
    }

    static double specificForce(Vector3dc acceleration, Vector3dc gravity) {
        return acceleration.distance(gravity) / VacuumPropulsion.STANDARD_GRAVITY;
    }

    static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    static String signedWatts(double watts) {
        return String.format(Locale.ROOT, watts >= 0.05 ? "+%.1f" : "%.1f", Math.abs(watts) < 0.05 ? 0 : watts);
    }

    static double fraction(double amount, double capacity) {
        return capacity > 0 ? Math.clamp(amount / capacity, 0, 1) : Double.NaN;
    }

    static boolean lowResource(double fraction) {
        return fraction < 0.10;
    }

    static int resourceColor(double fraction, int color) {
        return lowResource(fraction) ? WARNING : color;
    }

    static boolean highHeat(float ratio) {
        return ratio >= 0.7F;
    }

    static int heatColor(float ratio, long millis) {
        if (ratio > 1) {
            return pulse(millis) ? WARNING : INACTIVE;
        }
        return highHeat(ratio) ? ORANGE : AMBER;
    }

    static boolean pulse(long millis) {
        return Math.floorMod(millis, 500) < 250;
    }

    record Distance(String number, boolean kilometers) {}
}
