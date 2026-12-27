package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;

/** Power allocation in watts and proportional battery settlement in joules. */
final class ElectricalPower {
    private ElectricalPower() {}

    record Allocation(boolean controlPowered, double controlDraw, double deviceScale) {}

    static Allocation allocate(double stored, double generation, double control, double devices) {
        if (stored > 0 || generation >= control && generation - control >= devices) {
            return new Allocation(true, control, 1);
        }
        double controlDraw = Math.min(generation, control);
        double scale = devices > 0 ? (generation - controlDraw) / devices : 1;
        return new Allocation(generation >= control, controlDraw, scale);
    }

    /** Fill or drain each battery by the same fraction of its free space or remaining charge. */
    static void balance(double[] stored, double[] capacity, double change) {
        if (change == 0) {
            return;
        }
        if (change < 0) {
            double total = Arrays.stream(stored).sum();
            if (total > 0) {
                double remaining = Math.max(0, 1 + change / total);
                for (int node = 0; node < stored.length; node++) {
                    stored[node] *= remaining;
                }
            }
            return;
        }
        charge(stored, capacity, change);
    }

    /** Return the joules actually stored so an external supply can keep the remainder. */
    static double charge(double[] stored, double[] capacity, double change) {
        if (change <= 0) return 0;
        double free = 0;
        for (int node = 0; node < stored.length; node++) {
            free += capacity[node] - stored[node];
        }
        if (change >= free) {
            System.arraycopy(capacity, 0, stored, 0, stored.length);
            return free;
        }
        double fraction = change / free;
        for (int node = 0; node < stored.length; node++) {
            stored[node] += (capacity[node] - stored[node]) * fraction;
        }
        return change;
    }
}
