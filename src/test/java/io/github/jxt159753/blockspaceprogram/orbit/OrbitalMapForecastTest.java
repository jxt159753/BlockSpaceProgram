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
    public void patchesAtMostThreeTimesAndStopsAtTheNextBoundary() {
        var result = OrbitalMapForecast.calculate(new StepConic(0, 0), false, null, null, 0).coast();
        assertEquals(List.of(0, 1, 2, 3), result.legs().stream().map(leg -> leg.conic().center()).toList());
        assertEquals(3, result.markers().size());
        assertEquals(40, result.to(), 0);
    }

    @Test
    public void findsClosestPositionsAtTheSameTimeAndPhaseOnEqualOrbits() {
        var system = OrbitalSystem.legacy();
        var source = new OrbitalMapOrbits(system, homeOrbit(70_000, 0, 0, 0));
        var target = new OrbitalMapOrbits(system, homeOrbit(75_000, 0, 0, 0.3));
        var track = OrbitalMapForecast.background(source, false, 0);
        var destination = OrbitalMapForecast.ephemeris(target, false, null, 0, track.to());
        var approach = OrbitalMapForecast.closest(track, destination);
        assertNotNull(approach);
        assertEquals(0.3 / (2 * Math.PI / source.period() - 2 * Math.PI / target.period()), approach.seconds(), 0.01);
        assertEquals(5_000, approach.distance(), 1e-4);
        assertEquals(source.absolute(approach.seconds()).position(), approach.shipPosition());
        assertEquals(target.absolute(approach.seconds()).position(), approach.targetPosition());
        assertTrue(approach.relativeSpeed() > 0);
        var sameRadius = homeOrbit(70_000, 0, 0, 0.6);
        assertEquals(0.6, OrbitalPlanner.circularPhase(system, source.orbit(), sameRadius, 0), 1e-12);
        assertNull(OrbitalPlanner.hohmann(system, source.orbit(), sameRadius, 0));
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
