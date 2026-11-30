package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;
import java.util.Locale;

public final class PlaneSeparationBenchmark {
    private static volatile int result;

    private PlaneSeparationBenchmark() {}

    public static void main(String[] args) {
        var structure = PlaneSeparationFixtures.benchmark(PlaneSeparationTestBlocks.load().marker());
        int warmup = 300;
        var old = new long[500];
        var current = new long[old.length];
        for (int i = -warmup; i < old.length; i++) {
            long start = System.nanoTime();
            result = HullAssembly.splitMarkers(structure).regions().size();
            long midpoint = System.nanoTime();
            result += HullAssembly.split(structure).regions().size();
            long finish = System.nanoTime();
            if (i >= 0) {
                old[i] = midpoint - start;
                current[i] = finish - midpoint;
            }
        }
        Arrays.sort(old);
        Arrays.sort(current);
        int median = old.length / 2;
        System.out.printf(Locale.ROOT, "%d blocks, 10 seeds on distinct planes, %d regions (baseline + prototype)%n",
                structure.size(), result);
        System.out.printf(Locale.ROOT, "baseline %.3f ms, prototype %.3f ms, ratio %.2f (median of %d)%n",
                old[median] / 1e6, current[median] / 1e6, (double) current[median] / old[median], old.length);
    }
}
