package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Patch the conics with the same SOI solver used by orbital coasting. */
public record OrbitMap3dPlan(List<Leg> legs, List<Node> nodes, List<Marker> markers) {
    private static final int MAX_PATCHES = 3;
    private static final int SEGMENTS = 96;
    private static final double MAX_LOOK_AHEAD = 24 * 3600;
    private static final double UNBOUND_SPAN = 4 * 3600;

    public static OrbitMap3dPlan calculate(OrbitalSystem system, Orbit start, double now, List<ManeuverNode> burns) {
        var plan = new Builder(system, start, now);
        for (var burn : burns.stream().filter(n -> n.seconds() > now && n.seconds() <= now + MAX_LOOK_AHEAD)
                .sorted(Comparator.comparingDouble(ManeuverNode::seconds)).limit(8).toList()) {
            if (!plan.coast(burn.seconds())) {
                break;
            }
            plan.burn(burn);
        }
        double limit = now + MAX_LOOK_AHEAD;
        double end = plan.time + viewSpan(system, plan.orbit);
        // Allow each encountered frame its own full coast, including the exit back into the parent.
        while (plan.time < Math.min(end, limit) && plan.coast(Math.min(end, limit))) {
            end = plan.legStart + viewSpan(system, plan.orbit);
        }
        return new OrbitMap3dPlan(List.copyOf(plan.legs), List.copyOf(plan.nodes), List.copyOf(plan.markers));
    }

    private static double viewSpan(OrbitalSystem system, Orbit orbit) {
        double period = orbit.elements().period(system.body(orbit.center()).gravitationalParameter());
        return Double.isFinite(period) ? period : UNBOUND_SPAN;
    }

    @Nullable
    public OrbitalPlanner.Approach closestTo(OrbitalSystem system, Orbit target) {
        if (legs.isEmpty()) {
            return null;
        }
        double from = legs.getFirst().from();
        double to = legs.getLast().to();
        return OrbitalPlanner.closestApproach(seconds -> {
            for (int i = legs.size() - 1; i > 0; i--) {
                var leg = legs.get(i);
                if (seconds >= leg.from()) {
                    return system.absoluteState(leg.orbit(), seconds);
                }
            }
            return system.absoluteState(legs.getFirst().orbit(), seconds);
        }, system.forecast(target, from, to), from, to);
    }

    private static final class Builder {
        private final OrbitalSystem system;
        private final List<Leg> legs = new ArrayList<>();
        private final List<Node> nodes = new ArrayList<>();
        private final List<Marker> markers = new ArrayList<>();
        private Orbit orbit;
        private double time;
        private double legStart;
        private int patches;
        private boolean stopped;

        Builder(OrbitalSystem system, Orbit orbit, double time) {
            this.system = system;
            this.orbit = orbit;
            this.time = this.legStart = time;
        }

        boolean coast(double until) {
            if (stopped || until <= time) {
                return !stopped;
            }
            var conics = system.conics(orbit, time, until);
            for (int index = 1; index < conics.size(); index++) {
                Orbit next = conics.get(index);
                double crossing = next.elements().epochSeconds();
                if (!append(crossing) || patches == MAX_PATCHES) {
                    stopped = true;
                    return false;
                }
                boolean entry = system.body(next.center()).orbit() != null
                        && system.body(next.center()).orbit().center().equals(orbit.center());
                markers.add(new Marker(entry ? Kind.ENTRY : Kind.EXIT, crossing,
                        system.absoluteState(orbit, crossing).position(), entry ? next.center() : orbit.center(), 0));
                orbit = next;
                legStart = crossing;
                patches++;
            }
            return append(until);
        }

        void burn(ManeuverNode burn) {
            var state = system.relativeState(orbit, time);
            Vec3 prograde = state.velocity().normalize();
            Vec3 normal = state.position().cross(state.velocity()).normalize();
            var changed = burn.apply(system, orbit);
            nodes.add(new Node(burn, system.absoluteState(orbit, time).position(), prograde, normal, prograde.cross(normal)));
            orbit = changed;
            legStart = time;
        }

        private boolean append(double until) {
            CelestialBody body = system.body(orbit.center());
            double mu = body.gravitationalParameter();
            double impact = system.relativeState(orbit, time).position().length() < body.radius() ? time
                    : orbit.elements().inwardCrossing(mu, body.radius(), time);
            double end = Math.min(until, impact);
            if (end > time) {
                var points = new ArrayList<Vec3>(SEGMENTS + 1);
                for (int i = 0; i <= SEGMENTS; i++) {
                    points.add(system.absoluteState(orbit, time + (end - time) * i / SEGMENTS).position());
                }
                legs.add(new Leg(orbit, time, end, !nodes.isEmpty(), List.copyOf(points)));
                var elements = orbit.elements();
                double period = elements.period(mu);
                if (Double.isFinite(period) && elements.eccentricity() > 1e-5) {
                    apsis(Kind.PERIAPSIS, 0, period, end, orbit.elements().periapsis() - body.radius());
                    apsis(Kind.APOAPSIS, Math.PI, period, end, orbit.elements().apoapsis() - body.radius());
                } else if (elements.eccentricity() > 1) {
                    double axis = -elements.semiMajorAxis();
                    double at = elements.epochSeconds() - elements.meanAnomalyAtEpoch() * axis / Math.sqrt(mu / axis);
                    markApsis(Kind.PERIAPSIS, at, end, elements.periapsis() - body.radius());
                }
            }
            time = end;
            if (impact <= until) {
                markers.add(new Marker(Kind.IMPACT, end, system.absoluteState(orbit, end).position(), body.id(), 0));
                stopped = true;
            }
            return !stopped;
        }

        private void apsis(Kind kind, double anomaly, double period, double end, double altitude) {
            var elements = orbit.elements();
            double at = elements.epochSeconds() + (anomaly - elements.meanAnomalyAtEpoch()) * period / (2 * Math.PI);
            at += Math.ceil((time - at) / period) * period;
            markApsis(kind, at, end, altitude);
        }

        private void markApsis(Kind kind, double at, double end, double altitude) {
            if (at >= time && at < end) {
                markers.add(new Marker(kind, at, system.absoluteState(orbit, at).position(), orbit.center(), altitude));
            }
        }
    }

    public record Leg(Orbit orbit, double from, double to, boolean planned, List<Vec3> points) {
        public ResourceLocation center() {
            return orbit.center();
        }
    }

    public record Node(ManeuverNode burn, Vec3 position, Vec3 prograde, Vec3 normal, Vec3 radial) {}

    public record Marker(Kind kind, double seconds, Vec3 position, ResourceLocation body, double altitude) {}

    public enum Kind { ENTRY, EXIT, IMPACT, PERIAPSIS, APOAPSIS }
}
