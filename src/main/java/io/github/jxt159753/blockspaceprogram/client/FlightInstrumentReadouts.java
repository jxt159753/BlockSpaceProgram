package io.github.jxt159753.blockspaceprogram.client;

import java.util.Locale;

final class FlightInstrumentReadouts {
    static final int MAIN = 0xFFE6F0FF;
    static final int MUTED = 0xFF9FB4CC;
    static final int INACTIVE = 0xFF32455D;
    static final int WARNING = 0xFFFF877E;
    static final int AMBER = 0xFFFFBF68;
    static final int ORANGE = 0xFFF4A17A;
    static final int GREEN = 0xFF68E593;
    static final int ELECTRIC = 0xFF6CEBC7;

    private FlightInstrumentReadouts() {}

    static String speed(double metersPerSecond) {
        return Double.isFinite(metersPerSecond) ? String.format(Locale.ROOT, "%,d", Math.round(metersPerSecond)) : "—";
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

    static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    static String signedWatts(double watts) {
        return String.format(Locale.ROOT, watts >= 0.05 ? "+%.1f" : "%.1f", Math.abs(watts) < 0.05 ? 0 : watts);
    }

    static double fraction(double amount, double capacity) {
        return capacity > 0 ? Math.clamp(amount / capacity, 0, 1) : Double.NaN;
    }

    static int resourceColor(double fraction, int color) {
        return fraction < 0.10 ? WARNING : color;
    }

    static int heatColor(float ratio, long millis) {
        if (ratio > 1) {
            return pulse(millis) ? WARNING : INACTIVE;
        }
        return ratio >= 0.7F ? ORANGE : AMBER;
    }

    static boolean pulse(long millis) {
        return Math.floorMod(millis, 500) < 250;
    }

    record Distance(String number, boolean kilometers) {}
}
