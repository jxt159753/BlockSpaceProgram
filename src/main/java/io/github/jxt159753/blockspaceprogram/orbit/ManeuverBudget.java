package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import java.util.List;

/** Full-throttle estimates for the selected burn and the remaining capacity of the current stage. */
public record ManeuverBudget(double seconds, double fuel, double electric, double remainingDeltaV, boolean supplied) {
    public double ignitionSeconds(Burn node) {
        return node.seconds() - seconds / 2;
    }

    public static ManeuverBudget estimate(VacuumPropulsion propulsion, List<Burn> chronological, Burn selected, double now) {
        double earlier = 0;
        for (var burn : chronological) {
            if (burn.equals(selected)) {
                break;
            }
            if (burn.seconds() >= now) {
                earlier += burn.deltaV().length();
            }
        }
        // With no staging, consecutive full-throttle burns consume the same resources as their cumulative delta-v.
        double requested = earlier + selected.deltaV().length();
        var before = propulsion.estimate(earlier);
        var after = propulsion.estimate(requested);
        double capacity = propulsion.estimate(Double.POSITIVE_INFINITY).deltaV();
        return new ManeuverBudget(after.seconds() - before.seconds(), after.fuel() - before.fuel(),
                after.electric() - before.electric(), capacity - requested, after.deltaV() >= requested);
    }
}
