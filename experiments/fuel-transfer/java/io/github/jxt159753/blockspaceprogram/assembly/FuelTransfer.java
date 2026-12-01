package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.Nullable;

/** One manual transfer between the existing engine supply groups of a live ship. */
public final class FuelTransfer {
    private static final AtomicLong NEXT_LAYOUT = new AtomicLong();

    private final long layout = NEXT_LAYOUT.incrementAndGet();
    private final int[] groups;
    private final int[] separationStages;
    private final double[] capacities;
    private final double[] fuel;
    private final BitSet damaged;
    private final Map<Integer, List<Integer>> segments = new LinkedHashMap<>();
    @Nullable
    private Order order;

    FuelTransfer(int[] groups, int[] separationStages, double[] capacities, double[] fuel, BitSet damaged) {
        this.groups = groups;
        this.separationStages = separationStages;
        this.capacities = capacities;
        this.fuel = fuel;
        this.damaged = damaged;
        for (int node = 0; node < groups.length; node++) {
            segments.computeIfAbsent(groups[node], group -> new ArrayList<>()).add(node);
        }
        segments.replaceAll((group, members) -> List.copyOf(members));
    }

    int group(int node) {
        return groups[node];
    }

    @Nullable
    Order order() {
        return order;
    }

    boolean start(long expectedLayout, int source, int target) {
        if (expectedLayout != layout || source == target || !segments.containsKey(source) || !segments.containsKey(target)
                || !(available(source, false) > 0) || !(available(target, true) > 0)) {
            return false;
        }
        order = new Order(source, target);
        return true;
    }

    boolean stop(long expectedLayout) {
        if (expectedLayout != layout || order == null) {
            return false;
        }
        order = null;
        return true;
    }

    /** Keep the order only if both supply groups survived in this fragment. */
    void inherit(@Nullable Order previous, int[] indices) {
        if (previous == null) {
            return;
        }
        int source = indices[previous.source()];
        int target = indices[previous.target()];
        if (source >= 0 && target >= 0) {
            start(layout, group(source), group(target));
        }
    }

    void inherit(@Nullable Order previous) {
        if (previous != null) {
            start(layout, previous.source(), previous.target());
        }
    }

    double tick(double limit, TankWriter writer) {
        if (order == null) {
            return 0;
        }
        double supply = available(order.source(), false);
        double room = available(order.target(), true);
        double moved = Math.min(limit, Math.min(supply, room));
        if (moved > 0) {
            // Add first so the mass tracker's running total remains positive.
            distribute(order.target(), moved, true, writer);
            distribute(order.source(), moved, false, writer);
        }
        if (moved >= supply || moved >= room) {
            order = null;
        }
        return moved;
    }

    private void distribute(int group, double remaining, boolean fill, TankWriter writer) {
        // Stable node order touches only as many tanks as the transfer needs in each tick.
        for (int node : segments.get(group)) {
            double moved = Math.min(remaining, availableInTank(node, fill));
            if (moved > 0) {
                writer.set(node, fill ? Math.min(capacities[node], fuel[node] + moved) : fuel[node] - moved);
                remaining -= moved;
                if (remaining <= 0) {
                    break;
                }
            }
        }
    }

    private double available(int group, boolean fill) {
        double total = 0;
        for (int node : segments.get(group)) {
            total += availableInTank(node, fill);
        }
        return total;
    }

    private double availableInTank(int node, boolean fill) {
        return damaged.get(node) ? 0 : fill ? capacities[node] - fuel[node] : fuel[node];
    }

    Reading reading(double deltaV) {
        var result = new ArrayList<Segment>(segments.size());
        segments.forEach((group, members) -> {
            double amount = available(group, false);
            result.add(new Segment(group, separationStages[group], members, amount, amount + available(group, true)));
        });
        return new Reading(layout, List.copyOf(result), order, deltaV);
    }

    @FunctionalInterface
    interface TankWriter {
        void set(int node, double remaining);
    }

    public record Segment(int id, int separationStage, List<Integer> nodes, double fuel, double capacity) {}

    public record Order(int source, int target) {}

    public record Reading(long layout, List<Segment> segments, @Nullable Order order, double deltaV) {}

    /** Server-thread interface for passengers, CC:Tweaked and KubeJS. */
    public interface Control {
        Reading fuelStatus();

        boolean startFuelTransfer(long layout, int source, int target);

        boolean stopFuelTransfer(long layout);
    }
}
