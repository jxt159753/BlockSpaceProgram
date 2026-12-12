package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;

/** One rate for the connected pad. Only the fractional millibucket carries over to the next active tick. */
final class PadFlow {
    private double fraction;

    int offer(double kgPerSecond, double kgPerMb, double missing) {
        if (!(missing > 0)) {
            fraction = 0;
            return 0;
        }
        double available = kgPerSecond / (20 * kgPerMb) + fraction;
        fraction = available % 1;
        return (int) Math.min(available, Math.ceil(missing / kgPerMb));
    }

    /** Equal shares per craft. A craft unable to use its share releases it to the others this tick. */
    static double[] shares(double kg, double[] deficits) {
        double[] shares = new double[deficits.length];
        double[] ordered = deficits.clone();
        Arrays.sort(ordered);
        double cap = 0;
        for (int i = 0; i < ordered.length; i++) {
            cap = kg / (ordered.length - i);
            if (cap <= ordered[i]) break;
            kg -= ordered[i];
        }
        for (int i = 0; i < shares.length; i++) shares[i] = Math.min(cap, deficits[i]);
        return shares;
    }

    /** The two stages can have different capacities and different initial fill levels. */
    static void distribute(double[] amounts, double[] capacity, double kg) {
        double missing = 0;
        for (int i = 0; i < amounts.length; i++) missing += capacity[i] - amounts[i];
        if (missing <= 0) return;
        double fraction = Math.min(1, kg / missing);
        for (int i = 0; i < amounts.length; i++) amounts[i] += (capacity[i] - amounts[i]) * fraction;
    }
}
