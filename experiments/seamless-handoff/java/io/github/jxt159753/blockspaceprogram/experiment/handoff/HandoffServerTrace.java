package io.github.jxt159753.blockspaceprogram.experiment.handoff;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public final class HandoffServerTrace {
    // An integrated server has a separate thread from its client.
    private static final ThreadLocal<HandoffServerTrace> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<List<UUID>> COMPLETED = new ThreadLocal<>();

    private final long started = System.nanoTime();
    private final List<Double> crewMillis = new ArrayList<>();
    private double restoreMillis;
    private double entryMillis;
    private double removalMillis;
    private boolean enteringOrbit;
    private @Nullable HandoffExperiment.RegionView region;

    public static void beginEntry() {
        var trace = new HandoffServerTrace();
        trace.enteringOrbit = true;
        CURRENT.set(trace);
    }

    public static void setEntryView(HandoffExperiment.RegionView view) {
        var trace = CURRENT.get();
        if (trace != null && trace.enteringOrbit) {
            trace.region = view;
        }
    }

    public static Optional<HandoffExperiment.RegionView> entryView() {
        var trace = CURRENT.get();
        return trace == null ? Optional.empty() : Optional.ofNullable(trace.region);
    }

    public static void endEntry() {
        CURRENT.remove();
    }

    public static HandoffServerTrace beginTransfer() {
        var trace = CURRENT.get();
        if (trace == null) {
            trace = new HandoffServerTrace();
            CURRENT.set(trace);
        } else {
            trace.entryMillis = since(trace.started);
        }
        return trace;
    }

    public static void restored(long start) {
        var trace = CURRENT.get();
        if (trace != null) {
            trace.restoreMillis = since(start);
        }
    }

    public static void moved(long start) {
        var trace = CURRENT.get();
        if (trace != null) {
            trace.crewMillis.add(since(start));
        }
    }

    public static void removed(long start) {
        var trace = CURRENT.get();
        if (trace != null) {
            trace.removalMillis += since(start);
        }
    }

    public void finish(UUID ship, ResourceLocation source, ResourceLocation target, int nodes, int blocks, boolean success) {
        CURRENT.remove();
        if (success) {
            var completed = COMPLETED.get();
            if (completed == null) {
                completed = new ArrayList<>();
                COMPLETED.set(completed);
            }
            completed.add(ship);
        }
        HandoffExperiment.LOGGER.info(String.format(Locale.ROOT,
                "handoff314 server mode=%s ship=%s %s->%s nodes=%d hull=%d success=%b total_ms=%.3f entry_ms=%.3f restore_ms=%.3f remove_source_ms=%.3f change_dimension_ms=%s",
                HandoffExperiment.MODE, ship, source, target, nodes, blocks, success, since(started), entryMillis, restoreMillis,
                removalMillis, crewMillis.stream().map(ms -> String.format(Locale.ROOT, "%.3f", ms)).toList()));
    }

    public static void finishTick(long start) {
        var completed = COMPLETED.get();
        if (completed != null) {
            COMPLETED.remove();
            HandoffExperiment.LOGGER.info(String.format(Locale.ROOT, "handoff314 server tick ships=%s tick_ms=%.3f",
                    completed, since(start)));
        }
    }

    private static double since(long start) {
        return (System.nanoTime() - start) / 1e6;
    }
}
