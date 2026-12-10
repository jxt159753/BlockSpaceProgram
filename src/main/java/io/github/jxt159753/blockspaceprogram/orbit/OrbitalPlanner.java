package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Conic;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class OrbitalPlanner {
    public static final double PREDICTION_SECONDS = 3600;
    public static final double NODE_LEAD_SECONDS = 3;
    public static final double MIN_PLANE_CHANGE_INCLINATION = Math.toRadians(0.01);
    private static final double TAU = 2 * Math.PI;
    private static final double MAX_TRANSFER_INCLINATION = Math.toRadians(1);
    private static final double MAX_TRANSFER_ECCENTRICITY = 0.1;
    private static final int WINDOW_SAMPLES = 96;
    private static final double PHASE_TOLERANCE = 1e-10;
    private static final int ENCOUNTER_STEPS = 32;
    private static final double CIRCULARIZATION_TOLERANCE = 1;

    private OrbitalPlanner() {}

    /** Set the apsis on the other side of the node radius using a burn along the current velocity. */
    public static AltitudePlan targetApsis(Conic<?> before, double seconds, double targetRadius, double mu, double soi) {
        var failure = radiusFailure(targetRadius, before.surfaceRadius(), soi);
        if (failure != null) {
            return new AltitudePlan(null, failure);
        }
        var state = before.relative(seconds);
        double radius = state.position().length();
        if (Math.abs(targetRadius - radius) <= CIRCULARIZATION_TOLERANCE) {
            return circularize(before, seconds, mu, soi);
        }

        // Equate specific energy at the node and at the requested apsis, using h/r for speed at the apsis.
        // A burn along the velocity scales both speed and angular momentum by the same factor.
        double radiusRatio = radius / targetRadius;
        double radiusDifference = (targetRadius - radius) / targetRadius;
        double scaledRadial = radiusRatio * state.position().normalize().dot(state.velocity().normalize());
        double denominator = radiusDifference * (1 + radiusRatio) + scaledRadial * scaledRadial;
        double speedSquared = 2 * (mu / radius) * radiusDifference / denominator;
        if (!(speedSquared > 0)) {
            return new AltitudePlan(null, AltitudeFailure.UNREACHABLE);
        }
        return altitudePlan(seconds, new OrbitVector(Math.sqrt(speedSquared) - state.velocity().length(), 0, 0));
    }

    /** Fit a circle at the node radius using the closest circular velocity in the current orbital plane. */
    public static AltitudePlan circularize(Conic<?> before, double seconds, double mu, double soi) {
        var state = before.relative(seconds);
        double radius = state.position().length();
        var failure = radiusFailure(radius, before.surfaceRadius(), soi);
        if (failure != null) {
            return new AltitudePlan(null, failure);
        }
        var frame = ManeuverFrame.from(state.position(), state.velocity());
        var tangent = frame.normal().cross(state.position().scale(1 / radius));
        var change = tangent.scale(Math.sqrt(mu / radius)).subtract(state.velocity());
        return altitudePlan(seconds, new OrbitVector(change.dot(frame.prograde()), change.dot(frame.normal()),
                change.dot(frame.radialOut())));
    }

    @Nullable
    private static AltitudeFailure radiusFailure(double radius, double surfaceRadius, double soi) {
        if (!Double.isFinite(radius)) {
            return AltitudeFailure.UNREACHABLE;
        }
        if (radius < surfaceRadius) {
            return AltitudeFailure.BELOW_SURFACE;
        }
        return radius > soi ? AltitudeFailure.OUTSIDE_SOI : null;
    }

    private static AltitudePlan altitudePlan(double seconds, OrbitVector deltaV) {
        double limit = ManeuverNode.MAX_COMPONENT;
        if (!(Math.abs(deltaV.x()) <= limit && Math.abs(deltaV.y()) <= limit && Math.abs(deltaV.z()) <= limit)) {
            return new AltitudePlan(null, AltitudeFailure.DELTA_V_LIMIT);
        }
        return new AltitudePlan(new Burn(seconds, deltaV), null);
    }

    public enum AltitudeFailure { BELOW_SURFACE, OUTSIDE_SOI, DELTA_V_LIMIT, UNREACHABLE }

    public record AltitudePlan(@Nullable Burn burn, @Nullable AltitudeFailure failure) {}

    /** Angle between the directed orbit normals, or NaN for orbits around different bodies. */
    public static double relativeInclination(Orbit from, Orbit target) {
        if (!from.center().equals(target.center())) {
            return Double.NaN;
        }
        var sourceNormal = normal(from.elements());
        var targetNormal = normal(target.elements());
        return Math.atan2(sourceNormal.cross(targetNormal).length(), sourceNormal.dot(targetNormal));
    }

    /** Match the target's direction of motion at the cheaper of the next two plane crossings. */
    @Nullable
    public static ManeuverNode matchPlane(OrbitalSystem system, Orbit from, Orbit target, double earliest) {
        if (!(relativeInclination(from, target) >= MIN_PLANE_CHANGE_INCLINATION)) {
            return null;
        }
        var sourceNormal = normal(from.elements());
        var targetNormal = normal(target.elements());
        var ascending = targetNormal.cross(sourceNormal);
        if (ascending.lengthSqr() < 1e-24) {
            return null;
        }
        double mu = system.body(from.center()).gravitationalParameter();
        double anomaly = angle(from.elements().periapsisDirection(), ascending, sourceNormal);
        var an = planeChange(from.elements(), targetNormal, mu, anomaly, earliest);
        var dn = planeChange(from.elements(), targetNormal, mu, anomaly + Math.PI, earliest);
        if (an == null || dn == null) {
            return an == null ? dn : an;
        }
        double anCost = an.deltaV().length();
        double dnCost = dn.deltaV().length();
        if (Math.max(anCost, dnCost) < 1.01 * Math.min(anCost, dnCost)) {
            return an.seconds() <= dn.seconds() ? an : dn;
        }
        return anCost < dnCost ? an : dn;
    }

    @Nullable
    private static ManeuverNode planeChange(OrbitElements source, Vec3 targetNormal, double mu, double anomaly,
                                            double earliest) {
        double seconds = source.timeAtTrueAnomaly(mu, anomaly, earliest);
        if (!Double.isFinite(seconds)) {
            return null;
        }
        var state = source.stateAt(mu, seconds);
        var radial = state.position().scale(1 / state.position().length());
        var velocity = state.velocity();
        double tangentialSpeed = radial.cross(velocity).length();
        var delta = targetNormal.cross(radial).scale(tangentialSpeed)
                .add(radial.scale(velocity.dot(radial))).subtract(velocity);
        var frame = ManeuverFrame.from(OrbitalMapOrbits.vector(state.position()), OrbitalMapOrbits.vector(velocity));
        var change = OrbitalMapOrbits.vector(delta);
        return new ManeuverNode(seconds,
                new Vec3(change.dot(frame.prograde()), change.dot(frame.normal()), change.dot(frame.radialOut())));
    }

    public static TransferEligibility transferEligibility(Orbit from, Orbit target) {
        if (!from.center().equals(target.center())) {
            return TransferEligibility.DIFFERENT_CENTER;
        }
        if (from.elements().eccentricity() > MAX_TRANSFER_ECCENTRICITY) {
            return TransferEligibility.SHIP_ECCENTRICITY;
        }
        if (target.elements().eccentricity() > MAX_TRANSFER_ECCENTRICITY) {
            return TransferEligibility.TARGET_ECCENTRICITY;
        }
        if (relativeInclination(from, target) > MAX_TRANSFER_INCLINATION) {
            return TransferEligibility.INCLINATION;
        }
        return Math.abs(from.elements().semiMajorAxis() - target.elements().semiMajorAxis()) >= 1
                ? TransferEligibility.AVAILABLE : TransferEligibility.AXIS_SEPARATION;
    }

    public enum TransferEligibility {
        AVAILABLE, DIFFERENT_CENTER, SHIP_ECCENTRICITY, TARGET_ECCENTRICITY, INCLINATION, AXIS_SEPARATION
    }

    /** A prograde-only half-turn transfer from the first available departure time. */
    @Nullable
    public static TransferWindow hohmann(OrbitalSystem system, Orbit from, Orbit target, double now, double earliest) {
        if (transferEligibility(from, target) != TransferEligibility.AVAILABLE) {
            return null;
        }
        double mu = system.body(from.center()).gravitationalParameter();
        var geometry = new TransferGeometry(from.elements(), target.elements(), mu, normal(from.elements()),
                normal(target.elements()), target.elements().periapsisDirection());
        double departure = transferDeparture(geometry, Math.max(earliest, from.elements().epochSeconds()), 0);
        if (!Double.isFinite(departure)) {
            return null;
        }
        return new TransferWindow(phase(system, from, target, now), phase(system, from, target, departure),
                new ManeuverNode(departure, new Vec3(geometry.arc(departure, 0).deltaV(), 0, 0)));
    }

    /** Aim the half-turn inward and solve for the periapsis of the conic after entering the target's SOI. */
    @Nullable
    public static TransferWindow hohmann(OrbitalSystem system, Orbit from, CelestialBody target, double periapsis,
                                         double now, double earliest) {
        var targetOrbit = target.orbit();
        if (targetOrbit == null || transferEligibility(from, targetOrbit) != TransferEligibility.AVAILABLE) {
            return null;
        }
        double soi = system.sphereOfInfluence(target.id());
        if (!(periapsis > target.radius() && periapsis < soi)) {
            return null;
        }

        double mu = system.body(from.center()).gravitationalParameter();
        var geometry = new TransferGeometry(from.elements(), targetOrbit.elements(), mu, normal(from.elements()),
                normal(targetOrbit.elements()), targetOrbit.elements().periapsisDirection());
        double start = Math.max(earliest, from.elements().epochSeconds());
        var node = encounterNode(system, from, target, geometry, periapsis, now, start);
        if (node == null) {
            double first = transferDeparture(geometry, start, 0);
            double last = transferDeparture(geometry, start, soi);
            // A change of aim can push a departure before the lead time, wrapping it to the next window.
            // If bisection crossed that discontinuity, solve again with the earlier window excluded.
            if (Math.abs(last - first) > from.elements().period(mu) / 2) {
                node = encounterNode(system, from, target, geometry, periapsis, now, (first + last) / 2);
            }
        }
        return node == null ? null : new TransferWindow(phase(system, from, targetOrbit, now),
                phase(system, from, targetOrbit, node.seconds()), node);
    }

    @Nullable
    private static ManeuverNode encounterNode(OrbitalSystem system, Orbit from, CelestialBody target,
                                               TransferGeometry geometry, double periapsis, double now, double start) {
        double tolerance = Math.min(1, (periapsis - target.radius()) * 0.001);
        double low = 0;
        double high = system.sphereOfInfluence(target.id());
        for (int step = 0; step < ENCOUNTER_STEPS; step++) {
            double inward = (low + high) / 2;
            double departure = transferDeparture(geometry, start, inward);
            if (!Double.isFinite(departure)) {
                return null;
            }
            var node = new ManeuverNode(departure, new Vec3(geometry.arc(departure, inward).deltaV(), 0, 0));
            var transfer = node.apply(system, from);
            var patch = system.nextPatch(transfer, departure, departure + transfer.elements().period(geometry.mu()));
            if (patch == null || !patch.center().equals(target.id())) {
                high = inward;
                continue;
            }

            // The sign keeps a retrograde pass on the low side of the prograde solution.
            double radius = patch.elements().periapsis();
            double achieved = normal(patch.elements()).dot(geometry.targetNormal()) > 0 ? radius : -radius;
            if (Math.abs(achieved - periapsis) <= tolerance) {
                var track = OrbitalMapForecast.calculate(new OrbitalMapOrbits(system, from), false,
                        OrbitalMapOrbits.maneuver(node), null, now).preview();
                var pe = track == null ? null : track.markers().stream().filter(marker ->
                        marker.kind() == OrbitalMapForecast.Kind.PERIAPSIS && marker.body().equals(target.id()))
                        .findFirst().orElse(null);
                if (pe == null || Math.abs(pe.altitude() + target.radius() - periapsis) > tolerance) {
                    return null;
                }
                var relative = track.legs().get(pe.leg()).conic().relative(pe.seconds());
                var radial = OrbitalMapOrbits.vector(geometry.target().stateAt(geometry.mu(), pe.seconds()).position());
                if (relative.position().dot(radial) >= 0
                        || relative.position().cross(relative.velocity()).dot(OrbitalMapOrbits.vector(geometry.targetNormal())) <= 0) {
                    return null;
                }
                return node;
            }
            if (achieved < periapsis) {
                low = inward;
            } else {
                high = inward;
            }
        }
        return null;
    }

    private static double transferDeparture(TransferGeometry geometry, double start, double inward) {
        var source = geometry.source();
        var target = geometry.target();
        double mu = geometry.mu();
        double sourcePeriod = source.period(mu);
        double sourceRate = TAU / sourcePeriod;
        double targetRate = TAU / target.period(mu);
        double drift = targetRate - sourceRate;
        double synodicPeriod = TAU / Math.abs(drift);
        if (!Double.isFinite(synodicPeriod)) {
            return Double.NaN;
        }

        double initialAnomaly = geometry.targetAnomaly(source.stateAt(mu, start).position());
        double initialPhase = targetRate * (target.timeAtTrueAnomaly(mu, initialAnomaly, start) - start);
        DoubleUnaryOperator phaseError = offset -> {
            var arc = geometry.arc(start + offset, inward);
            double arrivalPhase = targetRate * (target.timeAtTrueAnomaly(mu, arc.targetAnomaly(), start) - start);
            // The opposition direction advances with the source. Unwrap its small periodic correction around that motion.
            double correction = Math.IEEEremainder(arrivalPhase - initialPhase - sourceRate * offset, TAU);
            return drift * offset + targetRate * arc.flightSeconds() - initialPhase - correction;
        };
        return start + firstWindow(phaseError, synodicPeriod, sourcePeriod, drift);
    }

    @Nullable
    public static Double transferPhase(OrbitalSystem system, Orbit from, Orbit target, double now) {
        return transferEligibility(from, target) == TransferEligibility.AVAILABLE ? phase(system, from, target, now) : null;
    }

    private static double phase(OrbitalSystem system, Orbit from, Orbit target, double seconds) {
        return angle(system.relativeState(from, seconds).position(), system.relativeState(target, seconds).position(),
                normal(from.elements()));
    }

    private static Vec3 normal(OrbitElements elements) {
        double i = elements.inclination();
        double node = elements.longitudeOfAscendingNode();
        return new Vec3(Math.sin(i) * Math.sin(node), -Math.sin(i) * Math.cos(node), Math.cos(i));
    }

    private static double angle(Vec3 from, Vec3 to, Vec3 normal) {
        return Math.atan2(normal.dot(from.cross(to)), from.dot(to));
    }

    private static double firstWindow(DoubleUnaryOperator phase, double synodic, double period, double drift) {
        if (synodic <= 2 * period) {
            return firstCrossing(phaseSamples(phase, synodic), phase, 0, synodic);
        }

        // Each source revolution repeats the same transfer geometry, with a constant drift in target phase.
        // Skip revolutions whose entire phase range misses every multiple of 2π.
        var samples = phaseSamples(phase, period);
        double minimum = samples.stream().mapToDouble(PhaseSample::value).min().orElseThrow();
        double maximum = samples.stream().mapToDouble(PhaseSample::value).max().orElseThrow();
        double next = TAU * Math.ceil((minimum - PHASE_TOLERANCE) / TAU);
        double gap = next <= maximum + PHASE_TOLERANCE ? 0 : drift > 0 ? next - maximum : minimum - (next - TAU);
        double revolutions = Math.ceil(Math.max(0, gap - PHASE_TOLERANCE) / Math.abs(drift * period));
        double offset = revolutions * period;
        if (offset > synodic) {
            return Double.NaN;
        }
        return offset + firstCrossing(samples, phase, revolutions * (drift * period), synodic - offset);
    }

    private static List<PhaseSample> phaseSamples(DoubleUnaryOperator phase, double duration) {
        var samples = new ArrayList<PhaseSample>(WINDOW_SAMPLES + 1);
        for (int step = 0; step <= WINDOW_SAMPLES; step++) {
            double seconds = duration * step / WINDOW_SAMPLES;
            samples.add(new PhaseSample(seconds, phase.applyAsDouble(seconds)));
        }
        // Refine sampled extrema so two crossings near a turning point are searched in time order.
        int count = samples.size();
        for (int index = 1; index < count - 1; index++) {
            var before = samples.get(index - 1);
            var middle = samples.get(index);
            var after = samples.get(index + 1);
            boolean minimum = middle.value() < before.value() && middle.value() < after.value();
            boolean maximum = middle.value() > before.value() && middle.value() > after.value();
            if (minimum || maximum) {
                var objective = minimum ? phase : (DoubleUnaryOperator) seconds -> -phase.applyAsDouble(seconds);
                double seconds = OrbitalApproach.closestTime(objective, before.seconds(), after.seconds(), 4);
                samples.add(new PhaseSample(seconds, phase.applyAsDouble(seconds)));
            }
        }
        samples.sort(Comparator.comparingDouble(PhaseSample::seconds));
        return samples;
    }

    private static double firstCrossing(List<PhaseSample> samples, DoubleUnaryOperator phase, double shift, double limit) {
        var before = samples.getFirst();
        for (int index = 1; index < samples.size(); index++) {
            var after = samples.get(index);
            if (after.seconds() > limit) {
                after = new PhaseSample(limit, phase.applyAsDouble(limit));
            }
            double start = before.value() + shift;
            double end = after.value() + shift;
            if (Double.isFinite(start) && Double.isFinite(end)) {
                boolean rising = end >= start;
                double crossing = TAU * (rising ? Math.ceil((start - PHASE_TOLERANCE) / TAU)
                        : Math.floor((start + PHASE_TOLERANCE) / TAU));
                if (Math.abs(start - crossing) <= PHASE_TOLERANCE) {
                    return before.seconds();
                }
                if (crossing >= Math.min(start, end) - PHASE_TOLERANCE
                        && crossing <= Math.max(start, end) + PHASE_TOLERANCE) {
                    double lo = before.seconds();
                    double hi = after.seconds();
                    for (int step = 0; step < 48; step++) {
                        double mid = (lo + hi) / 2;
                        if ((phase.applyAsDouble(mid) + shift < crossing) == rising) {
                            lo = mid;
                        } else {
                            hi = mid;
                        }
                    }
                    return (lo + hi) / 2;
                }
            }
            if (after.seconds() >= limit) {
                break;
            }
            before = after;
        }
        return Double.NaN;
    }

    private record PhaseSample(double seconds, double value) {}

    private record TransferArc(double targetAnomaly, double flightSeconds, double deltaV) {}

    private record TransferGeometry(OrbitElements source, OrbitElements target, double mu, Vec3 sourceNormal,
                                    Vec3 targetNormal, Vec3 targetPeriapsis) {
        double targetAnomaly(Vec3 departurePosition) {
            // Lift the opposite ray into the target plane while preserving its azimuth in the departure plane.
            var opposite = departurePosition.scale(-1);
            var arrival = opposite.subtract(sourceNormal.scale(opposite.dot(targetNormal) / sourceNormal.dot(targetNormal)));
            return angle(targetPeriapsis, arrival, targetNormal);
        }

        TransferArc arc(double seconds, double inward) {
            var before = source.stateAt(mu, seconds);
            double targetAnomaly = targetAnomaly(before.position());
            double departureRadius = before.position().length();
            double arrivalRadius = target.semiLatusRectum() / (1 + target.eccentricity() * Math.cos(targetAnomaly)) - inward;
            // Opposite radii sum to 2/p in inverse radius. The burn scales the entire velocity and thus angular momentum.
            double parameter = 2 * departureRadius / (1 + departureRadius / arrivalRadius);
            double speedFactor = Math.sqrt(parameter / source.semiLatusRectum());
            var transfer = OrbitElements.fromState(mu,
                    new OrbitalState(before.position(), before.velocity().scale(speedFactor)), seconds);
            double arrival = angle(transfer.periapsisDirection(), before.position().scale(-1), sourceNormal);
            double flight = transfer.timeAtTrueAnomaly(mu, arrival, seconds) - seconds;
            return new TransferArc(targetAnomaly, flight, (speedFactor - 1) * before.velocity().length());
        }
    }

    static double hohmannTransferSeconds(double transferAxis, double mu) {
        return Math.PI * transferAxis / Math.sqrt(mu / transferAxis);
    }

    /** Search a finite forecast interval and refine each sampled local minimum. */
    public static Approach closestApproach(DoubleFunction<OrbitalState> ship, DoubleFunction<OrbitalState> target,
                                           double from, double to) {
        return closestApproach(ship, target, from, to, OrbitalApproach.SAMPLES);
    }

    static Approach closestApproach(DoubleFunction<OrbitalState> ship, DoubleFunction<OrbitalState> target,
                                    double from, double to, int steps) {
        double time = OrbitalApproach.closestTime(t -> separation(ship, target, t), from, to, steps);
        return approach(ship, target, time);
    }

    /** Resolve the first surface crossing when closestApproach predicts a path inside the target body. */
    public static Approach surfaceContact(DoubleFunction<OrbitalState> ship, DoubleFunction<OrbitalState> target,
                                          double from, Approach closest, double radius) {
        double time = OrbitalApproach.contactTime(t -> separation(ship, target, t), from, closest.seconds(), radius);
        return approach(ship, target, time);
    }

    private static double separation(DoubleFunction<OrbitalState> ship, DoubleFunction<OrbitalState> target,
                                     double seconds) {
        return ship.apply(seconds).position().distanceToSqr(target.apply(seconds).position());
    }

    private static Approach approach(DoubleFunction<OrbitalState> ship, DoubleFunction<OrbitalState> target,
                                     double seconds) {
        var a = ship.apply(seconds);
        var b = target.apply(seconds);
        return new Approach(seconds, a.position(), b.position(), a.velocity().distanceTo(b.velocity()));
    }

    public record TransferWindow(double currentPhase, double departurePhase, ManeuverNode node) {}

    public record Approach(double seconds, Vec3 shipPosition, Vec3 targetPosition, double relativeSpeed) {
        public double distanceSquared() {
            return shipPosition.distanceToSqr(targetPosition);
        }

        public double distance() {
            return Math.sqrt(distanceSquared());
        }
    }
}
