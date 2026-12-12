package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** The conic and time at the first inward crossing of a handoff shell. */
record OrbitalDescent(Orbit orbit, double seconds) {
    static double firstTime(OrbitalSystem system, Orbit orbit, double radius, double from) {
        var elements = orbit.elements();
        if (radius <= elements.periapsis() || radius >= elements.apoapsis()) {
            return Double.POSITIVE_INFINITY;
        }
        double mu = system.body(orbit.center()).gravitationalParameter();
        // Keep crossings at a segment endpoint despite roundoff in the time of the root.
        return Math.max(from, elements.inwardCrossing(mu, radius, from - timeTolerance(from)));
    }

    static double firstTime(OrbitalSystem system, Orbit orbit, double radius) {
        // The stored conic stays at the crossing leg until the target level restores the ship.
        return firstTime(system, orbit, radius, orbit.elements().epochSeconds());
    }

    static boolean reached(double crossing, double until) {
        return Double.isFinite(crossing) && crossing <= until + timeTolerance(until);
    }

    private static double timeTolerance(double seconds) {
        return Math.max(1e-9, 4 * Math.ulp(seconds));
    }

    static Propagation advance(OrbitalSystem system, Orbit orbit, double from, double to,
            Map<ResourceLocation, Double> radii, BiConsumer<Orbit, Orbit> onPatch) {
        if (radii.isEmpty()) {
            return new Propagation(system.advance(orbit, from, to, onPatch), null);
        }
        while (true) {
            double crossing = firstTime(system, orbit, radii.getOrDefault(orbit.center(), 0.0));
            if (reached(crossing, from)) {
                return new Propagation(orbit, new OrbitalDescent(orbit, crossing));
            }
            double end = Math.min(to, crossing);
            var next = system.nextPatch(orbit, from, end);
            if (next == null || reached(crossing, next.elements().epochSeconds())) {
                var descent = reached(crossing, to) ? new OrbitalDescent(orbit, crossing) : null;
                return new Propagation(orbit, descent);
            }
            onPatch.accept(orbit, next);
            orbit = next;
            from = next.elements().epochSeconds();
        }
    }

    OrbitalState state(OrbitalSystem system) {
        return system.relativeState(orbit, seconds);
    }

    record Propagation(Orbit orbit, @Nullable OrbitalDescent descent) {}
}
