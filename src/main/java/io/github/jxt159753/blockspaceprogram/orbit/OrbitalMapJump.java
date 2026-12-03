package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import org.jetbrains.annotations.Nullable;

/** Absolute orbital seconds for the map's jump buttons. */
public final class OrbitalMapJump {
    private static final double LEAD_SECONDS = 30;

    private OrbitalMapJump() {}

    public static double nextSoi(Track<?> coast, double now) {
        return coast.markers().stream()
                .filter(marker -> (marker.kind() == Kind.ENTRY || marker.kind() == Kind.EXIT) && marker.seconds() >= now)
                .mapToDouble(marker -> marker.seconds()).min().orElse(Double.NaN);
    }

    public static double beforeClosest(@Nullable Approach approach) {
        return approach == null ? Double.NaN : approach.seconds() - LEAD_SECONDS;
    }

    public static double beforeNode(Burn node, @Nullable ManeuverBudget budget) {
        double ignition = budget != null && Double.isFinite(budget.seconds()) && budget.seconds() > 0
                ? budget.ignitionSeconds(node) : node.seconds();
        return ignition - LEAD_SECONDS;
    }
}
