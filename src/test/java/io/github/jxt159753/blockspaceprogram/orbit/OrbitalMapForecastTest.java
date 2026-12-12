package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Conic;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Motion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Patch;
import java.util.List;
import org.junit.Test;

public class OrbitalMapForecastTest {
    @Test
    public void remainingVelocityTracksAProgradeBurnOnACircularOrbit() {
        var conic = new OrbitalMapOrbits(OrbitalSystem.legacy(), homeOrbit(69_000, 0, 0, 0));
        double mu = conic.body().gravitationalParameter();
        double nodeTime = 50;
        var node = new Burn(nodeTime, new OrbitVector(40, 0, 0));
        var execution = OrbitalMapForecast.execution(conic, node, 2);
        assertNotNull(execution);
        var before = conic.absolute(nodeTime);
        var prograde = conic.relative(nodeTime).velocity().normalize();
        assertEquals(0, prograde.subtract(execution.direction()).length(), 1e-12);

        var remainingBefore = execution.remainingVelocity(nodeTime, before, mu);
        assertEquals(40, remainingBefore.length(), 1e-9);
        assertEquals(0, remainingBefore.normalize().subtract(prograde).length(), 1e-12);

        var partialBurn = new Motion(before.position(), before.velocity().add(prograde.scale(25)));
        var remainingAfterPartialBurn = execution.remainingVelocity(nodeTime, partialBurn, mu);
        assertEquals(15, remainingAfterPartialBurn.length(), 1e-9);
        assertEquals(0, remainingAfterPartialBurn.normalize().subtract(prograde).length(), 1e-12);

        var fullBurn = new Motion(before.position(), before.velocity().add(prograde.scale(40)));
        assertEquals(0, execution.remainingVelocity(nodeTime, fullBurn, mu).length(), 1e-9);
    }

    @Test
    public void remainingVelocityPropagatesANormalBurnBeforeAndAfterTheNode() {
        var conic = new OrbitalMapOrbits(OrbitalSystem.legacy(), homeOrbit(69_000, 0, 0, 0));
        double mu = conic.body().gravitationalParameter();
        double nodeTime = 50;
        var node = new Burn(nodeTime, new OrbitVector(0, 35, 0));
        var execution = OrbitalMapForecast.execution(conic, node, 2);
        assertNotNull(execution);
        assertEquals(0, execution.direction().subtract(OrbitVector.NORTH).length(), 1e-12);

        var remaining = execution.remainingVelocity(nodeTime, conic.absolute(nodeTime), mu);
        assertEquals(35, remaining.length(), 1e-9);
        assertEquals(0, remaining.normalize().subtract(OrbitVector.NORTH).length(), 1e-12);

        var burned = conic.burn(node);
        assertNotNull(burned);
        for (double sampleTime : new double[] { nodeTime - 8, nodeTime + 8 }) {
            var actual = burned.absolute(sampleTime);
            assertEquals(0, execution.remainingVelocity(sampleTime, actual, mu).length(), 1e-9);
        }
        assertNull(OrbitalMapForecast.execution(conic, node, nodeTime + 1));
    }

    @Test
    public void remainingVelocityAccountsForTheActualRadiusDuringAFiniteBurn() {
        var system = OrbitalSystem.legacy();
        double mu = system.body(OrbitalSystem.MOTHER_PLANET).gravitationalParameter();
        var conic = new OrbitalMapOrbits(system, homeOrbit(160_000, 0, 0, 0));
        var execution = OrbitalMapForecast.execution(conic, new Burn(50, new OrbitVector(60, 0, 0)), 2);
        assertNotNull(execution);
        var expected = execution.planned().relative(92);
        var actual = new Motion(expected.position().normalize().scale(expected.position().length() - 140), expected.velocity());
        var correction = execution.remainingVelocity(92, actual, mu);
        assertTrue(correction.dot(expected.velocity()) > 0);
        double expectedEnergy = 0.5 * expected.velocity().lengthSquared() - mu / expected.position().length();
        double actualEnergy = 0.5 * actual.velocity().add(correction).lengthSquared() - mu / actual.position().length();
        assertEquals(expectedEnergy, actualEnergy, 1e-8);
    }

    @Test
    public void coversARevolutionAndMarksItsApsidesAndPlaneCrossings() {
        var system = OrbitalSystem.legacy();
        var orbit = homeOrbit(92_000, 0.16, 0.56, -1.1);
        var conic = new OrbitalMapOrbits(system, orbit);
        var referenceConic = new OrbitalMapOrbits(system, homeOrbit(84_000, 0, 0.28, 0.2));
        var normal = referenceConic.normal();
        var track = OrbitalMapForecast.calculate(conic, false, null, normal, 37).coast();
        var leg = track.legs().getFirst();
        assertEquals(1, track.legs().size());
        assertEquals(conic.period(), leg.to() - leg.from(), 1e-8);
        assertEquals(0, leg.points().getFirst().position().subtract(leg.points().getLast().position()).length(), 1e-7);
        assertEquals(List.of(Kind.PERIAPSIS, Kind.APOAPSIS, Kind.ASCENDING, Kind.DESCENDING),
                track.markers().stream().map(OrbitalMapForecast.Marker::kind).toList());
        for (var marker : track.markers()) {
            assertTrue(marker.seconds() >= leg.from() && marker.seconds() < leg.to());
            assertTrue(leg.points().contains(new OrbitalMapForecast.Point(marker.seconds(), marker.position())));
            if (marker.kind() == Kind.ASCENDING || marker.kind() == Kind.DESCENDING) {
                assertEquals(0, marker.position().dot(normal), 1e-7);
                assertEquals(marker.kind() == Kind.ASCENDING, conic.relative(marker.seconds()).velocity().dot(normal) > 0);
            } else {
                assertEquals(marker.altitude(), marker.position().length() - conic.surfaceRadius(), 1e-7);
            }
        }
    }

    @Test
    public void farTransferShowsTheFlybyAndReturnToTheFirstImpact() {
        var home = OrbitalSystem.legacy().body(OrbitalSystem.MOTHER_PLANET);
        double mu = home.gravitationalParameter();
        double parking = 69_000;
        double lunarRadius = 590_000;
        double burnTime = 65;
        double transferAxis = (parking + lunarRadius) / 2;
        double transferTime = OrbitalPlanner.hohmannTransferSeconds(transferAxis, mu);
        double homeRate = Math.sqrt(mu / parking) / parking;
        double lunarRate = Math.sqrt(mu / lunarRadius) / lunarRadius;
        double lunarPhase = Math.PI - lunarRate * transferTime + (homeRate - lunarRate) * burnTime - 0.24;
        var system = OrbitalSystem.withMoonOrbit(homeOrbit(lunarRadius, 0, 0, lunarPhase).elements());
        double boost = Math.sqrt(mu / parking) * (Math.sqrt(lunarRadius / transferAxis) - 1);
        var forecast = OrbitalMapForecast.calculate(new OrbitalMapOrbits(system, homeOrbit(parking, 0, 0, 0)), false,
                new Burn(burnTime, new OrbitVector(boost, 0, 0)), OrbitVector.NORTH, 0);
        var preview = forecast.preview();
        assertNotNull(preview);
        assertEquals(List.of(OrbitalSystem.MOTHER_PLANET, OrbitalSystem.MOON, OrbitalSystem.MOTHER_PLANET),
                preview.legs().stream().map(leg -> leg.conic().center()).toList());
        assertEquals(burnTime, preview.from(), 0);
        assertTrue(preview.to() > 3_600);
        assertEquals(preview.impact().seconds(), preview.to(), 0);
        assertEquals(home.radius(), preview.impact().position().length(), 1e-6);
        assertEquals(List.of(Kind.ENTRY, Kind.EXIT), preview.markers().stream().map(OrbitalMapForecast.Marker::kind)
                .filter(kind -> kind == Kind.ENTRY || kind == Kind.EXIT).toList());
        for (int i = 1; i < preview.legs().size(); i++) {
            var before = preview.legs().get(i - 1);
            var after = preview.legs().get(i);
            assertEquals(before.to(), after.from(), 0);
            assertEquals(0, before.points().getLast().position().subtract(after.points().getFirst().position()).length(), 1e-5);
        }
    }

    @Test
    public void ordersNodesAndUsesTheArrivalConicForLunarCapture() {
        var home = OrbitalSystem.legacy().body(OrbitalSystem.MOTHER_PLANET);
        double mu = home.gravitationalParameter();
        double parking = 69_000;
        double lunarRadius = 590_000;
        double transferAxis = (parking + lunarRadius) / 2;
        double transferTime = OrbitalPlanner.hohmannTransferSeconds(transferAxis, mu);
        double launchTime = 65;
        double lunarPhase = Math.PI - Math.sqrt(mu / lunarRadius) / lunarRadius * (transferTime + launchTime)
                + Math.sqrt(mu / parking) / parking * launchTime - 0.24;
        var system = OrbitalSystem.withMoonOrbit(homeOrbit(lunarRadius, 0, 0, lunarPhase).elements());
        var initial = new OrbitalMapOrbits(system, homeOrbit(parking, 0, 0, 0));
        double boost = Math.sqrt(mu / parking) * (Math.sqrt(lunarRadius / transferAxis) - 1);
        var departure = new Burn(launchTime, new OrbitVector(boost, 0, 0));
        var flyby = OrbitalMapForecast.calculate(initial, true, departure, OrbitVector.NORTH, 1).preview();
        var arrival = flyby.legs().stream().filter(leg -> leg.conic().center().equals(OrbitalSystem.MOON))
                .findFirst().orElseThrow().conic();
        double periapsis = flyby.markers().stream().filter(marker -> marker.kind() == Kind.PERIAPSIS
                        && marker.body().equals(OrbitalSystem.MOON))
                .findFirst().orElseThrow().seconds();
        var moon = system.body(OrbitalSystem.MOON);
        var entry = arrival.relative(periapsis);
        double captureDeltaV = Math.sqrt(moon.gravitationalParameter() / entry.position().length()) - entry.velocity().length();
        var capture = new Burn(periapsis, new OrbitVector(captureDeltaV, 0, 0));
        var expired = new Burn(0, new OrbitVector(5_000, 0, 0));

        var plan = OrbitalMapForecast.calculatePlan(initial, true, List.of(capture, expired, departure), OrbitVector.NORTH, 1);

        assertEquals(List.of(departure, capture), plan.nodes().stream().map(OrbitalMapForecast.Node::burn).toList());
        assertEquals(launchTime, plan.departure().to(), 0);
        var second = plan.nodes().getLast();
        var incoming = plan.nodes().getFirst().after().legs().getLast();
        var closed = second.after().legs().getFirst();
        assertEquals(incoming.conic(), second.before());
        assertEquals(OrbitalSystem.MOON, incoming.conic().center());
        assertEquals(OrbitalSystem.MOON, closed.conic().center());
        assertEquals(periapsis, incoming.to(), 0);
        assertEquals(periapsis, closed.from(), 0);
        assertEquals(incoming.from(), incoming.centerFrom(), 0);
        assertEquals(incoming.from(), second.centerFrom(), 0);
        assertEquals(incoming.from(), closed.centerFrom(), 0);
        assertEquals(OrbitalSystem.MOON, second.center());
        assertEquals(0, incoming.points().getLast().position().subtract(second.position()).length(), 1e-6);
        assertEquals(0, closed.points().getFirst().position().subtract(second.position()).length(), 1e-6);
        var atBurn = incoming.conic().relative(periapsis);
        assertEquals(ManeuverFrame.from(atBurn.position(), atBurn.velocity()), second.frame());
        assertEquals(1, second.after().legs().size());
        assertEquals(closed.conic().period(), closed.to() - closed.from(), 1e-8);
        var end = closed.conic().relative(closed.to());
        assertEquals(0, end.position().subtract(atBurn.position()).length(), 1e-6);
    }

    @Test
    public void convertsVelocityAlignedComponentsOnAnEccentricOrbit() {
        var frame = ManeuverFrame.from(new OrbitVector(4, 0, 0), new OrbitVector(3, 4, 0));
        var components = new OrbitVector(10, -3, 5);
        var impulse = frame.toInertial(components);
        assertEquals(10, impulse.dot(frame.prograde()), 1e-12);
        assertEquals(-3, impulse.dot(frame.normal()), 1e-12);
        assertEquals(5, impulse.dot(frame.radialOut()), 1e-12);
        assertTrue(frame.radialOut().x() > 0);
        assertEquals(0, frame.prograde().dot(frame.radialOut()), 1e-12);
    }

    @Test
    public void patchesAtMostThreeTimesAndStopsAtTheNextBoundary() {
        var result = OrbitalMapForecast.calculate(new StepConic(0, 0), false, null, null, 0).coast();
        assertEquals(List.of(0, 1, 2, 3), result.legs().stream().map(leg -> leg.conic().center()).toList());
        assertEquals(3, result.markers().size());
        assertEquals(40, result.to(), 0);
    }

    @Test
    public void jumpUsesTheFirstUpcomingSoiCrossingAndArrivesOnItsNewLeg() {
        var system = OrbitalSystem.legacy();
        var flyby = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(
                345_000, 0, Math.PI, 0, 0, -0.5, 0));
        var coast = OrbitalMapForecast.calculate(new OrbitalMapOrbits(system, flyby), false, null, null, 0).coast();
        double entry = OrbitalMapJump.nextSoi(coast, 0);
        double entryTick = Math.ceil(entry * 20) / 20;
        var inside = system.advance(flyby, 0, entryTick);
        assertEquals(OrbitalSystem.MOON, inside.center());
        assertEquals(inside.elements().epochSeconds(), entry, 0.001);

        double exit = OrbitalMapJump.nextSoi(coast, entryTick);
        double exitTick = Math.ceil(exit * 20) / 20;
        var outside = system.advance(inside, entryTick, exitTick);
        assertEquals(OrbitalSystem.MOTHER_PLANET, outside.center());
        assertEquals(outside.elements().epochSeconds(), exit, 0.001);

        var circular = new OrbitalMapOrbits(system, homeOrbit(70_000, 0, 0, 0));
        var noCrossing = OrbitalMapForecast.calculate(circular, false, null, null, 0).coast();
        assertTrue(Double.isNaN(OrbitalMapJump.nextSoi(noCrossing, 0)));
    }

    @Test
    public void nodeJumpUsesEstimatedIgnitionOrTheNodeTime() {
        var node = new Burn(200, new OrbitVector(10, 0, 0));
        assertEquals(150, OrbitalMapJump.beforeNode(node, new ManeuverBudget(40, 0, 0, 0, true)), 0);
        assertEquals(170, OrbitalMapJump.beforeNode(node, new ManeuverBudget(0, 0, 0, 0, false)), 0);
        assertEquals(170, OrbitalMapJump.beforeNode(node, null), 0);
        assertTrue(Double.isNaN(OrbitalMapJump.beforeClosest(null)));
    }

    @Test
    public void findsClosestPositionsAtTheSameTimeAndGatesPhaseByAxisSeparation() {
        var system = OrbitalSystem.legacy();
        var source = new OrbitalMapOrbits(system, homeOrbit(70_000, 0, 0, 0));
        var target = new OrbitalMapOrbits(system, homeOrbit(75_000, 0, 0, 0.3));
        var track = OrbitalMapForecast.background(source, false, 0);
        var destination = OrbitalMapForecast.ephemeris(target, false, null, 0, track.to());
        var approach = OrbitalMapForecast.closest(track, destination);
        assertNotNull(approach);
        double closestTime = 0.3 / (2 * Math.PI / source.period() - 2 * Math.PI / target.period());
        assertEquals(closestTime, approach.seconds(), 0.01);
        assertEquals(closestTime - 30, OrbitalMapJump.beforeClosest(approach), 0.01);
        assertEquals(5_000, approach.distance(), 1e-4);
        assertEquals(source.absolute(approach.seconds()).position(), approach.shipPosition());
        assertEquals(target.absolute(approach.seconds()).position(), approach.targetPosition());
        assertTrue(approach.relativeSpeed() > 0);
        var sameRadius = homeOrbit(70_000, 0, 0, 0.6);
        assertEquals(0.3, OrbitalPlanner.transferPhase(system, source.orbit(), target.orbit(), 0), 1e-12);
        assertNull(OrbitalPlanner.transferPhase(system, source.orbit(), sameRadius, 0));
        assertNull(OrbitalPlanner.hohmann(system, source.orbit(), sameRadius, 0, OrbitalPlanner.NODE_LEAD_SECONDS));
    }

    private static Orbit homeOrbit(double radius, double eccentricity, double inclination, double anomaly) {
        return new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(radius, eccentricity, inclination, 0.5, 0.3, anomaly, 0));
    }

    private record StepConic(Integer center, double epoch) implements Conic<Integer> {
        @Override public double period() { return 100; }
        @Override public double surfaceRadius() { return 1; }
        @Override public double periapsis() { return 2; }
        @Override public double apoapsis() { return 2; }
        @Override public OrbitVector periapsisAxis() { return new OrbitVector(1, 0, 0); }
        @Override public Motion relative(double seconds) { return absolute(seconds); }
        @Override public Motion absolute(double seconds) { return new Motion(new OrbitVector(2, seconds, 0), OrbitVector.NORTH); }
        @Override public double timeAtAnomaly(double anomaly, double from) { return Double.POSITIVE_INFINITY; }
        @Override public double surfaceCrossing(double from, boolean inward) { return Double.POSITIVE_INFINITY; }
        @Override public Patch<Integer> nextPatch(double from, double to) {
            return new Patch<>(epoch + 10, center + 1, true, new StepConic(center + 1, epoch + 10));
        }
        @Override public Conic<Integer> burn(Burn burn) { return this; }
    }
}
