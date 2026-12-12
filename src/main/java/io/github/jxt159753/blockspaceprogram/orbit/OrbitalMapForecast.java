package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.Nullable;

/** Map prediction over conics supplied by the orbital propagator. All times are absolute orbit seconds. */
public record OrbitalMapForecast<B>(Track<B> coast, Track<B> departure, List<Node<B>> nodes, @Nullable Track<B> preview) {
    private static final int MAX_PATCHES = 3;
    private static final int SEGMENTS = 192;
    private static final double UNBOUND_SECONDS = 4 * 3600;
    private static final double SURFACE_TOLERANCE = 1e-6;

    public interface Conic<B> {
        B center();
        double epoch();
        double period();
        double surfaceRadius();
        double periapsis();
        double apoapsis();
        OrbitVector periapsisAxis();
        Motion relative(double seconds);
        Motion absolute(double seconds);
        double timeAtAnomaly(double anomaly, double from);
        double surfaceCrossing(double from, boolean inward);
        @Nullable Patch<B> nextPatch(double from, double to);
        @Nullable Conic<B> burn(Burn burn);
    }

    public static <B> OrbitalMapForecast<B> calculate(Conic<B> conic, boolean live, @Nullable Burn burn,
                                                     @Nullable OrbitVector referenceNormal, double now) {
        return calculatePlan(conic, live, burn == null ? List.of() : List.of(burn), referenceNormal, now);
    }

    public static List<Burn> chronological(List<Burn> burns) {
        return burns.stream().sorted(Comparator.comparingDouble(Burn::seconds)).toList();
    }

    /** Burns at or after the forecast start, in the order they would be reached. */
    public static List<Burn> futureBurns(Conic<?> conic, List<Burn> burns, double now) {
        double from = startSeconds(conic, now);
        return chronological(burns).stream().filter(burn -> burn.seconds() >= from).toList();
    }

    private static double startSeconds(Conic<?> conic, double now) {
        return Math.max(now, conic.epoch());
    }

    public static <B> OrbitalMapForecast<B> calculatePlan(Conic<B> conic, boolean live, List<Burn> burns,
                                                         @Nullable OrbitVector referenceNormal, double now) {
        double from = startSeconds(conic, now);
        var future = futureBurns(conic, burns, now);
        var coast = trace(conic, live, from, Double.POSITIVE_INFINITY, true, MAX_PATCHES, referenceNormal, Detail.MARKERS).track();
        if (future.isEmpty()) {
            return new OrbitalMapForecast<>(coast, coast, List.of(), null);
        }
        // A transfer window can fall after the first revolution shown on the map.
        var arrival = trace(conic, live, from, future.getFirst().seconds(), false, MAX_PATCHES,
                referenceNormal, live ? Detail.MARKERS : Detail.STATES);
        var departure = !live || arrival.stopped() ? coast : arrival.track();
        int patches = arrival.patches();
        var nodes = new ArrayList<Node<B>>(future.size());
        var legs = new ArrayList<Leg<B>>();
        var markers = new ArrayList<Marker<B>>();
        for (int index = 0; index < future.size() && !arrival.stopped(); index++) {
            var burn = future.get(index);
            var before = arrival.conic();
            double centerFrom = arrival.centerFrom();
            var relative = before.relative(burn.seconds());
            var frame = ManeuverFrame.from(relative.position(), relative.velocity());
            var position = before.absolute(burn.seconds()).position();
            var changed = before.burn(burn);
            if (changed == null) {
                nodes.add(new Node<>(burn, position, frame, null, before, centerFrom));
                break;
            }
            boolean last = index + 1 == future.size();
            double until = last ? Double.POSITIVE_INFINITY : future.get(index + 1).seconds();
            // A burn splits the conic without entering a new sphere of influence.
            arrival = trace(changed, false, burn.seconds(), until, last, MAX_PATCHES - patches,
                    referenceNormal, Detail.MARKERS, centerFrom);
            patches += arrival.patches();
            var after = arrival.track();
            nodes.add(new Node<>(burn, position, frame, after, before, centerFrom));
            for (var marker : after.markers()) {
                markers.add(new Marker<>(marker.kind(), marker.seconds(), marker.position(), marker.body(),
                        marker.altitude(), legs.size() + marker.leg()));
            }
            legs.addAll(after.legs());
        }
        var preview = legs.isEmpty() ? null : new Track<>(List.copyOf(legs), List.copyOf(markers),
                legs.getFirst().from(), legs.getLast().to());
        return new OrbitalMapForecast<>(coast, departure, List.copyOf(nodes), preview);
    }

    public static <B> Track<B> background(Conic<B> conic, boolean live, double now) {
        return trace(conic, live, startSeconds(conic, now), Double.POSITIVE_INFINITY, true, MAX_PATCHES,
                null, Detail.GEOMETRY).track();
    }

    /** Target states over the search interval, including its scheduled burn even beyond its displayed revolution. */
    public static <B> Track<B> ephemeris(Conic<B> conic, boolean live, @Nullable Burn burn, double now, double to) {
        double from = startSeconds(conic, now);
        if (to <= from) {
            return new Track<>(List.of(), List.of(), from, from);
        }
        if (burn == null || burn.seconds() < from || burn.seconds() >= to) {
            return trace(conic, live, from, to, false, MAX_PATCHES, null, Detail.STATES).track();
        }
        var before = trace(conic, live, from, burn.seconds(), false, MAX_PATCHES, null, Detail.STATES);
        if (before.stopped()) {
            return before.track();
        }
        var changed = before.conic().burn(burn);
        var after = trace(changed == null ? before.conic() : changed, false, burn.seconds(), to, false,
                MAX_PATCHES - before.patches(), null, Detail.STATES).track();
        var legs = new ArrayList<>(before.track().legs());
        legs.addAll(after.legs());
        return new Track<>(List.copyOf(legs), List.of(), before.track().from(), after.to());
    }

    public Track<B> planned() {
        return preview == null || preview.legs().isEmpty() ? coast : preview;
    }

    /** Capture the next node's post-burn conic so thrust cannot move the target during execution. */
    @Nullable
    public static Execution execution(Conic<?> conic, Burn burn, double now) {
        double from = startSeconds(conic, now);
        if (burn.seconds() < from || !(burn.deltaV().length() > 0)) {
            return null;
        }
        var arrival = trace(conic, true, from, burn.seconds(), false, MAX_PATCHES, null, Detail.STATES);
        if (arrival.stopped()) {
            return null;
        }
        var before = arrival.conic();
        var after = before.burn(burn);
        if (after == null) {
            return null;
        }
        var motion = before.relative(burn.seconds());
        var direction = ManeuverFrame.from(motion.position(), motion.velocity()).toInertial(burn.deltaV()).normalize();
        return new Execution(after, direction);
    }

    private static <B> Trace<B> trace(Conic<B> conic, boolean live, double from, double until, boolean fullRevolution,
                                     int patchLimit, @Nullable OrbitVector reference, Detail detail) {
        return trace(conic, live, from, until, fullRevolution, patchLimit, reference, detail, from);
    }

    private static <B> Trace<B> trace(Conic<B> conic, boolean live, double from, double until, boolean fullRevolution,
                                     int patchLimit, @Nullable OrbitVector reference, Detail detail, double centerFrom) {
        var legs = new ArrayList<Leg<B>>();
        var markers = new ArrayList<Marker<B>>();
        boolean annotate = detail == Detail.MARKERS;
        double end;
        int patches = 0;
        boolean stopped;
        while (true) {
            double horizon = fullRevolution ? from + span(conic) : until;
            double impact = impact(conic, from);
            if (impact == from && live) {
                var motion = conic.relative(from);
                // Terrain can be below the reference sphere. Begin after an ascending ship clears it.
                double exit = motion.position().dot(motion.velocity()) > 0 ? conic.surfaceCrossing(from, false)
                        : Double.POSITIVE_INFINITY;
                if (exit >= horizon) {
                    return new Trace<>(new Track<>(List.of(), List.of(), horizon, horizon), conic, patches, true, centerFrom);
                }
                from = exit;
                centerFrom = exit;
                impact = impact(conic, from);
            }
            live = false;
            double limit = Math.min(horizon, impact);
            var patch = limit > from ? conic.nextPatch(from, limit) : null;
            end = patch == null ? limit : patch.seconds();
            if (end > from) {
                int first = markers.size();
                if (annotate) {
                    markLeg(conic, from, end, reference, legs.size(), markers);
                }
                var leg = conic;
                var times = annotate ? markers.subList(first, markers.size()).stream().map(Marker::seconds).sorted().toList()
                        : List.<Double>of();
                int segments = fullRevolution || !Double.isFinite(conic.period()) ? SEGMENTS
                        : Math.clamp((int) Math.ceil(SEGMENTS * (end - from) / conic.period()), 16, SEGMENTS);
                var points = detail == Detail.STATES ? List.<Point>of()
                        : sample(t -> leg.absolute(t).position(), from, end, times, segments);
                legs.add(new Leg<>(leg, from, end, points, centerFrom));
            }
            if (patch == null || patches == patchLimit) {
                stopped = patch != null || impact <= horizon;
                if (annotate && patch == null && impact <= horizon) {
                    markers.add(new Marker<>(Kind.IMPACT, end, conic.absolute(end).position(), conic.center(),
                            0, Math.max(0, legs.size() - 1)));
                }
                break;
            }
            if (annotate) {
                markers.add(new Marker<>(patch.entry() ? Kind.ENTRY : Kind.EXIT, end, conic.absolute(end).position(),
                        patch.body(), 0, Math.max(0, legs.size() - 1)));
            }
            patches++;
            conic = patch.next();
            from = end;
            centerFrom = end;
        }
        double start = legs.isEmpty() ? from : legs.getFirst().from();
        return new Trace<>(new Track<>(List.copyOf(legs), List.copyOf(markers), start, end), conic, patches, stopped,
                centerFrom);
    }

    private static double span(Conic<?> conic) {
        return Double.isFinite(conic.period()) ? conic.period() : UNBOUND_SECONDS;
    }

    private static double impact(Conic<?> conic, double from) {
        if (conic.periapsis() > conic.surfaceRadius()) {
            return Double.POSITIVE_INFINITY;
        }
        var state = conic.relative(from);
        double height = state.position().length() - conic.surfaceRadius();
        if (height < -SURFACE_TOLERANCE
                || height <= SURFACE_TOLERANCE && state.position().dot(state.velocity()) < 0) {
            return from;
        }
        return conic.periapsis() == conic.surfaceRadius() && conic.apoapsis() > conic.periapsis()
                ? conic.timeAtAnomaly(0, from) : conic.surfaceCrossing(from, true);
    }

    private static <B> void markLeg(Conic<B> conic, double from, double to, @Nullable OrbitVector reference,
                                    int leg, List<Marker<B>> markers) {
        if (conic.apoapsis() - conic.periapsis() > conic.periapsis() * 1e-5) {
            mark(conic, Kind.PERIAPSIS, 0, conic.periapsis() - conic.surfaceRadius(), from, to, leg, markers);
            if (Double.isFinite(conic.period())) {
                mark(conic, Kind.APOAPSIS, Math.PI, conic.apoapsis() - conic.surfaceRadius(), from, to, leg, markers);
            }
        }
        if (reference == null) {
            return;
        }
        var relative = conic.relative(from);
        var normal = relative.position().cross(relative.velocity()).normalize();
        var ascending = reference.cross(normal);
        if (ascending.lengthSquared() < 1e-12) {
            return;
        }
        var periapsis = conic.periapsisAxis();
        double anomaly = Math.atan2(normal.dot(periapsis.cross(ascending)), periapsis.dot(ascending));
        mark(conic, Kind.ASCENDING, anomaly, 0, from, to, leg, markers);
        mark(conic, Kind.DESCENDING, Math.IEEEremainder(anomaly + Math.PI, 2 * Math.PI), 0, from, to, leg, markers);
    }

    private static <B> void mark(Conic<B> conic, Kind kind, double anomaly, double altitude, double from, double to,
                                 int leg, List<Marker<B>> markers) {
        double at = conic.timeAtAnomaly(anomaly, from);
        if (at >= from && at < to) {
            markers.add(new Marker<>(kind, at, conic.absolute(at).position(), conic.center(), altitude, leg));
        }
    }

    public static List<Point> revolution(Conic<?> conic) {
        return sample(t -> conic.relative(t).position(), conic.epoch(), conic.epoch() + span(conic), List.of(), SEGMENTS);
    }

    private static List<Point> sample(DoubleFunction<OrbitVector> at, double from, double to, List<Double> markerTimes,
                                      int segments) {
        var points = new ArrayList<Point>(segments + 1 + markerTimes.size());
        int marker = 0;
        for (int index = 0; index <= segments; index++) {
            double time = index == segments ? to : from + (to - from) * index / segments;
            while (marker < markerTimes.size() && markerTimes.get(marker) < time) {
                double seconds = markerTimes.get(marker++);
                points.add(new Point(seconds, at.apply(seconds)));
            }
            points.add(new Point(time, at.apply(time)));
        }
        return List.copyOf(points);
    }

    @Nullable
    public static Approach closest(Track<?> ship, Track<?> target) {
        Approach best = null;
        for (var first : ship.legs()) {
            for (var second : target.legs()) {
                double from = Math.max(first.from(), second.from());
                double to = Math.min(first.to(), second.to());
                if (from <= to) {
                    best = nearer(best, approach(first.conic()::absolute, second.conic()::absolute, from, to, 0));
                }
            }
        }
        return best;
    }

    @Nullable
    public static Approach closest(Track<?> ship, DoubleFunction<Motion> target, double targetRadius) {
        Approach best = null;
        for (var leg : ship.legs()) {
            best = nearer(best, approach(leg.conic()::absolute, target, leg.from(), leg.to(), targetRadius));
        }
        return best;
    }

    @Nullable
    private static Approach nearer(@Nullable Approach first, Approach second) {
        if (first == null || second.contact() && !first.contact()) {
            return second;
        }
        if (first.contact()) {
            return second.contact() && second.seconds() < first.seconds() ? second : first;
        }
        return second.distance() < first.distance() ? second : first;
    }

    private static Approach approach(DoubleFunction<Motion> ship, DoubleFunction<Motion> target, double from,
                                     double to, double radius) {
        DoubleUnaryOperator separation = t -> ship.apply(t).position().subtract(target.apply(t).position()).lengthSquared();
        double time = OrbitalApproach.closestTime(separation, from, to, OrbitalApproach.MAP_PREVIEW_SAMPLES);
        boolean contact = radius > 0 && separation.applyAsDouble(time) <= (radius + SURFACE_TOLERANCE)
                * (radius + SURFACE_TOLERANCE);
        if (contact) {
            time = OrbitalApproach.contactTime(separation, from, time, radius);
        }
        var a = ship.apply(time);
        var b = target.apply(time);
        return new Approach(time, a.position(), b.position(), a.velocity().subtract(b.velocity()).length(), contact);
    }

    public enum Kind { PERIAPSIS, APOAPSIS, ASCENDING, DESCENDING, ENTRY, EXIT, IMPACT }

    public record Motion(OrbitVector position, OrbitVector velocity) {}
    public record Burn(double seconds, OrbitVector deltaV) {}
    public record Execution(Conic<?> planned, OrbitVector direction) {
        /** Account for the potential energy at the actual radius during a finite burn. */
        public OrbitVector remainingVelocity(double now, Motion actual, double gravitationalParameter) {
            var expected = planned.absolute(now);
            var remaining = expected.velocity().subtract(actual.velocity());
            if (!(gravitationalParameter > 0)) {
                return remaining;
            }
            var relative = planned.relative(now);
            double expectedRadius = relative.position().length();
            double actualRadius = actual.position().subtract(expected.position()).add(relative.position()).length();
            double speed = relative.velocity().length();
            if (!(expectedRadius > 0 && actualRadius > 0 && speed > 0)) {
                return remaining;
            }
            double speedSquared = speed * speed + 2 * gravitationalParameter
                    * (expectedRadius - actualRadius) / (expectedRadius * actualRadius);
            double targetSpeed = Math.sqrt(Math.max(0, speedSquared));
            return remaining.add(relative.velocity().scale((targetSpeed - speed) / speed));
        }
    }
    public record Node<B>(Burn burn, OrbitVector position, ManeuverFrame frame, @Nullable Track<B> after,
                          Conic<B> before, double centerFrom) {
        public B center() {
            return before.center();
        }
    }
    public record Patch<B>(double seconds, B body, boolean entry, Conic<B> next) {}
    public record Point(double seconds, OrbitVector position) {}
    /** The passage about the center can start before this conic leg when a burn splits the track. */
    public record Leg<B>(Conic<B> conic, double from, double to, List<Point> points, double centerFrom) {}
    public record Marker<B>(Kind kind, double seconds, OrbitVector position, B body, double altitude, int leg) {}
    public record Track<B>(List<Leg<B>> legs, List<Marker<B>> markers, double from, double to) {
        @Nullable
        public Marker<B> impact() {
            return markers.stream().filter(marker -> marker.kind() == Kind.IMPACT)
                    .min(Comparator.comparingDouble(Marker::seconds)).orElse(null);
        }
    }

    public record Approach(double seconds, OrbitVector shipPosition, OrbitVector targetPosition,
                           double relativeSpeed, boolean contact) {
        public double distance() {
            return shipPosition.subtract(targetPosition).length();
        }
    }

    private record Trace<B>(Track<B> track, Conic<B> conic, int patches, boolean stopped, double centerFrom) {}

    private enum Detail { STATES, GEOMETRY, MARKERS }
}
