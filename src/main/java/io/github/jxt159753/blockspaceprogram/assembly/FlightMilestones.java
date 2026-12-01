package io.github.jxt159753.blockspaceprogram.assembly;

final class FlightMilestones {
    private static final double ALTITUDE_RESET_RATIO = 0.95;
    private static final double MIN_PEAK_PRESSURE = 5_000;
    private static final double PEAK_DROP_RATIO = 0.90;
    private static final double PEAK_CONFIRM_SECONDS = 1;

    private FlightMilestones() {}

    static boolean liftoff(boolean armed, boolean airborne, double verticalSpeed) {
        return armed && airborne && verticalSpeed > 1;
    }

    static Crossing crossing(double previous, double altitude, double threshold, boolean blocked, boolean ascending) {
        boolean crossed = ascending ? previous < threshold && altitude >= threshold
                : previous >= threshold && altitude < threshold;
        boolean announce = crossed && !blocked;
        return new Crossing(announce, (blocked || announce) && altitude >= threshold * ALTITUDE_RESET_RATIO);
    }

    record Crossing(boolean announce, boolean blocked) {}

    record MaxQ(double peak, double belowPeakSeconds) {
        static final MaxQ EMPTY = new MaxQ(0, 0);

        MaxQ sample(double pressure, boolean ascending, double seconds) {
            if (confirmed()) {
                return this;
            }
            if (ascending && pressure > MIN_PEAK_PRESSURE && pressure > peak) {
                return new MaxQ(pressure, 0);
            }
            if (peak == 0) {
                return this;
            }
            if (pressure < peak * PEAK_DROP_RATIO) {
                return new MaxQ(peak, belowPeakSeconds + seconds);
            }
            return belowPeakSeconds == 0 ? this : new MaxQ(peak, 0);
        }

        boolean confirmed() {
            // Physics substeps may sum to just under one second due to rounding.
            return belowPeakSeconds >= PEAK_CONFIRM_SECONDS - 1e-9;
        }
    }
}
