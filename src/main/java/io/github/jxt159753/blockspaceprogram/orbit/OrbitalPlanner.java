package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.function.DoubleFunction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class OrbitalPlanner {
    public static final double PREDICTION_SECONDS = 3600;
    public static final double NODE_LEAD_SECONDS = 3;
    private static final double TAU = 2 * Math.PI;

    private OrbitalPlanner() {}

    /** The classical window for same-direction, coplanar circular orbits around a common primary. */
    @Nullable
    public static TransferWindow hohmann(OrbitalSystem system, Orbit from, Orbit target, double now) {
        var phase = circularPhase(system, from, target, now);
        if (phase == null) {
            return null;
        }
        double r1 = from.elements().semiMajorAxis();
        double r2 = target.elements().semiMajorAxis();
        if (Math.abs(r1 - r2) < 1) {
            return null;
        }

        double mu = system.body(from.center()).gravitationalParameter();
        double n1 = TAU / from.elements().period(mu);
        double n2 = TAU / target.elements().period(mu);
        double transferAxis = (r1 + r2) / 2;
        double flightTime = hohmannTransferSeconds(transferAxis, mu);
        double required = Math.IEEEremainder(Math.PI - n2 * flightTime, TAU);
        double relativeMotion = n2 - n1;
        double phaseAtLead = phase + relativeMotion * NODE_LEAD_SECONDS;
        double remaining = (required - phaseAtLead) * Math.signum(relativeMotion);
        double delay = (remaining - Math.floor(remaining / TAU) * TAU) / Math.abs(relativeMotion);
        double prograde = Math.sqrt(mu / r1) * (Math.sqrt(r2 / transferAxis) - 1);
        return new TransferWindow(phase, required, new ManeuverNode(now + NODE_LEAD_SECONDS + delay,
                new Vec3(prograde, 0, 0)));
    }

    @Nullable
    public static Double circularPhase(OrbitalSystem system, Orbit from, Orbit target, double now) {
        if (!from.center().equals(target.center()) || from.elements().eccentricity() > 1e-6
                || target.elements().eccentricity() > 1e-6) {
            return null;
        }
        var departure = system.relativeState(from, now);
        var destination = system.relativeState(target, now);
        Vec3 normal = departure.position().cross(departure.velocity()).normalize();
        Vec3 targetNormal = destination.position().cross(destination.velocity()).normalize();
        if (normal.dot(targetNormal) < Math.cos(1e-3)) {
            return null;
        }
        return Math.atan2(normal.dot(departure.position().cross(destination.position())),
                departure.position().dot(destination.position()));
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
