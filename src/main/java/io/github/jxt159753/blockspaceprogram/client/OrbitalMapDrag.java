package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Conic;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The incoming track stays fixed during a drag, while the allowed time window moves with the clock. */
record OrbitalMapDrag<B>(@Nullable Burn parent, Track<B> track) {
    static final double MIN_NODE_GAP = 1;

    /** The pending list is chronological and includes the selected node. */
    @Nullable
    static <B> OrbitalMapDrag<B> start(Conic<B> conic, boolean live, List<Burn> pending, Burn selected,
                                      OrbitVector referenceNormal, double now) {
        int index = pending.indexOf(selected);
        if (index < 0) {
            return null;
        }
        var earlier = OrbitalMapForecast.futureBurns(conic, pending.subList(0, index), now);
        var before = OrbitalMapForecast.calculatePlan(conic, live, earlier, referenceNormal, now);
        if (earlier.isEmpty()) {
            return new OrbitalMapDrag<>(null, before.coast());
        }
        if (before.nodes().size() != earlier.size()) {
            return null;
        }
        var parent = before.nodes().getLast();
        var track = parent.after();
        return track == null ? null : new OrbitalMapDrag<>(parent.burn(), track);
    }

    static Window window(List<Burn> burns, Burn selected, double now) {
        int index = burns.indexOf(selected);
        double earliest = now + OrbitalPlanner.NODE_LEAD_SECONDS;
        double latest = now + ManeuverNode.MAX_LEAD_SECONDS;
        if (index > 0) {
            earliest = Math.max(earliest, burns.get(index - 1).seconds() + MIN_NODE_GAP);
        }
        if (index + 1 < burns.size()) {
            latest = Math.min(latest, burns.get(index + 1).seconds() - MIN_NODE_GAP);
        }
        return new Window(earliest, latest);
    }

    record Window(double earliest, double latest) {
        boolean includes(double seconds) {
            return seconds >= earliest && seconds <= latest;
        }
    }
}
