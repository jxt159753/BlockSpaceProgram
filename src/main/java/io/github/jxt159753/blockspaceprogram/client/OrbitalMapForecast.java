package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

record OrbitalMapForecast(Path coast, @Nullable Path preview, @Nullable Vec3 nodePosition,
                          @Nullable OrbitalPlanner.Approach approach, boolean surfaceContact,
                          @Nullable OrbitalPlanner.TransferWindow window, @Nullable SurfaceImpact impact) {
    static OrbitalMapForecast calculate(OrbitalSystem system, Orbit orbit, boolean live, @Nullable ManeuverNode node,
                                       @Nullable CelestialBody targetBody, @Nullable OrbitalMapShip targetShip, double now) {
        if (live) {
            now = Math.max(now, orbit.elements().epochSeconds());
        }
        var body = system.body(orbit.center());
        double horizon = now + OrbitalPlanner.PREDICTION_SECONDS;
        double period = orbit.elements().period(body.gravitationalParameter());
        double coastSpan = Double.isFinite(period) ? Math.min(period, ManeuverNode.MAX_LEAD_SECONDS)
                : OrbitalPlanner.PREDICTION_SECONDS;
        double coastEnd = now + coastSpan;
        var arc = live ? SurfaceArc.visible(orbit, body, now, coastEnd)
                : new SurfaceArc(now, coastEnd, Double.POSITIVE_INFINITY);
        DoubleFunction<OrbitalState> coasting = live ? t -> system.absoluteState(orbit, t)
                : system.forecast(orbit, now, Math.max(Math.max(horizon, coastEnd), node == null ? now : node.seconds()));
        DoubleFunction<OrbitalState> coastLine = live ? t -> system.relativeState(orbit, t) : coasting;
        var coast = Path.sample(coastLine, arc.from(), arc.to());
        var impact = !Double.isFinite(arc.contact()) ? null
                : new SurfaceImpact(arc.contact(), coastLine.apply(arc.contact()).position());
        double start = arc.from();
        horizon = arc.to() <= start ? start : Math.min(horizon, arc.contact());
        DoubleFunction<OrbitalState> planned = coasting;
        DoubleFunction<OrbitalState> previewLine = null;
        Vec3 position = null;
        if (node != null && node.seconds() >= Math.max(start, orbit.elements().epochSeconds())
                && (!live || arc.to() > start && node.seconds() < arc.contact())) {
            position = coastLine.apply(node.seconds()).position();
            try {
                double end = node.seconds() + OrbitalPlanner.PREDICTION_SECONDS;
                if (live) {
                    Orbit changed = node.apply(system, orbit);
                    var burnArc = SurfaceArc.visible(changed, body, node.seconds(), end);
                    planned = t -> system.absoluteState(changed, t);
                    previewLine = t -> system.relativeState(changed, t);
                    start = burnArc.from();
                    horizon = burnArc.to();
                } else {
                    Orbit changed = node.preview(system, orbit, now);
                    planned = system.forecast(changed, node.seconds(), end);
                    previewLine = planned;
                    start = node.seconds();
                    horizon = end;
                }
            } catch (IllegalArgumentException ignored) {
                // A drag can momentarily cancel all tangential velocity, which has no Keplerian conic.
            }
        }
        var window = transferWindow(system, orbit, targetBody, targetShip, now);
        OrbitalPlanner.Approach approach = null;
        boolean surfaceContact = false;
        if (horizon > start && (targetBody != null || targetShip != null && targetShip.orbit() != null)) {
            DoubleFunction<OrbitalState> target = targetBody != null ? t -> system.bodyState(targetBody.id(), t)
                    : targetPath(system, targetShip, now, horizon);
            approach = OrbitalPlanner.closestApproach(planned, target, start, horizon);
            if (targetBody != null && approach.distance() <= targetBody.radius()) {
                surfaceContact = true;
                approach = OrbitalPlanner.surfaceContact(planned, target, start, approach, targetBody.radius());
            }
        }
        var preview = previewLine == null ? null
                : Path.sample(previewLine, start, surfaceContact ? approach.seconds() : horizon);
        return new OrbitalMapForecast(coast, preview, position, approach, surfaceContact, window, impact);
    }

    private static DoubleFunction<OrbitalState> targetPath(OrbitalSystem system, OrbitalMapShip ship, double now, double end) {
        if (ship.isLive()) {
            return t -> system.absoluteState(ship.orbit(), t);
        }
        var node = ship.maneuver().orElse(null);
        if (node != null && node.seconds() > now && node.seconds() >= ship.orbit().elements().epochSeconds()
                && node.seconds() < end) {
            var before = system.forecast(ship.orbit(), now, node.seconds());
            var after = system.forecast(node.preview(system, ship.orbit(), now), node.seconds(), end);
            return seconds -> seconds < node.seconds() ? before.apply(seconds) : after.apply(seconds);
        }
        return system.forecast(ship.orbit(), now, end);
    }

    @Nullable
    private static OrbitalPlanner.TransferWindow transferWindow(OrbitalSystem system, Orbit orbit,
                                                                 @Nullable CelestialBody body,
                                                                 @Nullable OrbitalMapShip target, double now) {
        Orbit destination = body != null ? body.orbit() : target == null ? null : target.orbit();
        return destination == null ? null : OrbitalPlanner.hohmann(system, orbit, destination, now);
    }

    record SurfaceImpact(double seconds, Vec3 position) {}

    private record SurfaceArc(double from, double to, double contact) {
        static SurfaceArc visible(Orbit orbit, CelestialBody body, double from, double to) {
            var elements = orbit.elements();
            double radius = body.radius();
            double mu = body.gravitationalParameter();
            if (elements.periapsis() >= radius) {
                return new SurfaceArc(from, to, Double.POSITIVE_INFINITY);
            }
            var state = elements.stateAt(mu, from);
            if (state.position().lengthSqr() < radius * radius) {
                // Terrain can sit below the reference radius. Draw after the conic emerges from it.
                double exit = state.position().dot(state.velocity()) > 0
                        ? elements.outwardCrossing(mu, radius, from) : Double.POSITIVE_INFINITY;
                if (exit >= to) {
                    return new SurfaceArc(to, to, Double.POSITIVE_INFINITY);
                }
                from = exit;
            }
            double contact = elements.inwardCrossing(mu, radius, from);
            return new SurfaceArc(from, Math.min(to, contact), contact);
        }
    }

    record Path(List<Vec3> positions, double from, double step) {
        private static final int SEGMENTS = 192;

        static Path sample(DoubleFunction<OrbitalState> source, double from, double to) {
            if (to <= from) {
                return new Path(List.of(), from, 0);
            }
            double step = (to - from) / SEGMENTS;
            var positions = new ArrayList<Vec3>(SEGMENTS + 1);
            for (int i = 0; i <= SEGMENTS; i++) {
                positions.add(source.apply(from + step * i).position());
            }
            return new Path(positions, from, step);
        }

        double pick(OrbitalMapViewport.Frame frame, Vec3 offset, double x, double y, double earliest) {
            if (positions.isEmpty()) {
                return Double.NaN;
            }
            double nearest = 36;
            double time = Double.NaN;
            var previous = frame.project(positions.getFirst().add(offset));
            for (int i = 1; i < positions.size(); i++) {
                var point = frame.project(positions.get(i).add(offset));
                double dx = point.x() - previous.x();
                double dy = point.y() - previous.y();
                double length = dx * dx + dy * dy;
                if (length > 0) {
                    double fraction = Math.clamp(((x - previous.x()) * dx + (y - previous.y()) * dy) / length, 0, 1);
                    double errX = previous.x() + dx * fraction - x;
                    double errY = previous.y() + dy * fraction - y;
                    double distance = errX * errX + errY * errY;
                    double seconds = from + step * (i - 1 + fraction);
                    if (seconds >= earliest && distance < nearest) {
                        nearest = distance;
                        time = seconds;
                    }
                }
                previous = point;
            }
            return time;
        }
    }
}
