package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;

/** Kilograms are continuous, but a pipe can only transfer whole millibuckets. */
final class PadFlow {
    private PadFlow() {}

    static int request(double available, double missing, double kgPerMb, double prepaid) {
        double need = Math.min(available, missing) - prepaid;
        return need > 0 ? (int) Math.ceil(need / kgPerMb) : 0;
    }

    /** Split evenly and redistribute the excess of the smallest tanks first. */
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

    static void distribute(double[] amounts, double[] deficits, double kg) {
        double missing = Arrays.stream(deficits).sum();
        if (missing <= 0) return;
        double fraction = Math.min(1, kg / missing);
        for (int i = 0; i < amounts.length; i++) amounts[i] += deficits[i] * fraction;
    }

    static <T> T select(Map<T, Integer> contacts, Comparator<T> order) {
        return contacts.keySet().stream().min(Comparator.<T>comparingInt(contacts::get).reversed()
                .thenComparing(order)).orElse(null);
    }
}
