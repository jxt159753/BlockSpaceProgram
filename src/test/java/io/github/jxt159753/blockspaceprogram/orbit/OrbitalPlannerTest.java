package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner.AltitudeFailure;
import java.util.SplittableRandom;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class OrbitalPlannerTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();
    private static final double MU = SYSTEM.body(OrbitalSystem.MOTHER_PLANET).gravitationalParameter();
    private static final double SURFACE = SYSTEM.body(OrbitalSystem.MOTHER_PLANET).radius();
    private static final double SOI = SYSTEM.sphereOfInfluence(OrbitalSystem.MOTHER_PLANET);
    private static final double TAU = 2 * Math.PI;
    private static final Orbit LOW_ORBIT = new Orbit(OrbitalSystem.MOTHER_PLANET,
            OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
    private static final double ENCOUNTER_ALTITUDE = 3_000;

    @Test
    public void raisesApoapsisFromACircularOrbitAtTheSelectedTime() {
        var source = orbit(SURFACE + 80_000, 0, 0.4, 0.2, 0.3, 0);
        double seconds = 123.45;
        var plan = OrbitalPlanner.targetApsis(new OrbitalMapOrbits(SYSTEM, source), seconds, SURFACE + 150_000, MU, SOI);
        assertNull(plan.failure());
        assertEquals(seconds, plan.burn().seconds(), 0);
        assertTrue(plan.burn().deltaV().x() > 0);
        assertEquals(0, plan.burn().deltaV().y(), 0);
        assertEquals(0, plan.burn().deltaV().z(), 0);

        var after = OrbitalMapOrbits.node(plan.burn()).apply(SYSTEM, source).elements();
        assertEquals(SURFACE + 80_000, after.periapsis(), 1e-6);
        assertEquals(SURFACE + 150_000, after.apoapsis(), 1e-6);
    }

    @Test
    public void circularizesAnEllipticalOrbitAtApoapsis() {
        var source = orbit(170_000, 0.2, 0.4, 0.7, 1.4, 0);
        double seconds = source.elements().period(MU) / 2;
        var plan = OrbitalPlanner.circularize(new OrbitalMapOrbits(SYSTEM, source), seconds, MU, SOI);
        assertNull(plan.failure());
        assertEquals(seconds, plan.burn().seconds(), 0);
        assertTrue(plan.burn().deltaV().x() > 0);

        var after = OrbitalMapOrbits.node(plan.burn()).apply(SYSTEM, source).elements();
        assertEquals(source.elements().apoapsis(), after.periapsis(), 1e-6);
        assertEquals(source.elements().apoapsis(), after.apoapsis(), 1e-6);
    }

    @Test
    public void lowersApoapsisByBurningRetrogradeAtPeriapsis() {
        var source = orbit(170_000, 0.2, 0, 0, 0, 0);
        var plan = OrbitalPlanner.targetApsis(new OrbitalMapOrbits(SYSTEM, source), 0, 180_000, MU, SOI);
        assertNull(plan.failure());
        assertTrue(plan.burn().deltaV().x() < 0);
        assertEquals(0, plan.burn().deltaV().y(), 0);
        assertEquals(0, plan.burn().deltaV().z(), 0);
        var after = OrbitalMapOrbits.node(plan.burn()).apply(SYSTEM, source).elements();
        assertEquals(source.elements().periapsis(), after.periapsis(), 1e-6);
        assertEquals(180_000, after.apoapsis(), 1e-6);
    }

    @Test
    public void targetsPeriapsisOffAnApsisWithOnlyTheAlongTrackComponent() {
        var source = orbit(170_000, 0.2, 0.4, 0.7, 1.4, 0);
        double seconds = source.elements().period(MU) / 4;
        var plan = OrbitalPlanner.targetApsis(new OrbitalMapOrbits(SYSTEM, source), seconds, 120_000, MU, SOI);
        assertNull(plan.failure());
        assertTrue(plan.burn().deltaV().x() < 0);
        assertEquals(0, plan.burn().deltaV().y(), 0);
        assertEquals(0, plan.burn().deltaV().z(), 0);
        var after = OrbitalMapOrbits.node(plan.burn()).apply(SYSTEM, source);
        assertEquals(120_000, after.elements().periapsis(), 1e-6);
        assertEquals(0, OrbitalPlanner.relativeInclination(source, after), 1e-12);
    }

    @Test
    public void circularizesWithARadialCorrectionWhenTheTargetIsWithinOneMeter() {
        var source = orbit(170_000, 0.2, 0.4, 0.7, 1.4, 0);
        var before = new OrbitalMapOrbits(SYSTEM, source);
        double seconds = source.elements().period(MU) / 4;
        double radius = before.relative(seconds).position().length();
        var plan = OrbitalPlanner.targetApsis(before, seconds, radius - 0.75, MU, SOI);
        assertNull(plan.failure());
        assertTrue(plan.burn().deltaV().z() < 0);
        var after = OrbitalMapOrbits.node(plan.burn()).apply(SYSTEM, source);
        assertEquals(radius, after.elements().periapsis(), 1e-6);
        assertEquals(radius, after.elements().apoapsis(), 1e-6);
        assertEquals(0, OrbitalPlanner.relativeInclination(source, after), 1e-12);
    }

    @Test
    public void rejectsTargetsBelowTheSurfaceOrOutsideTheSphereOfInfluence() {
        var before = new OrbitalMapOrbits(SYSTEM, LOW_ORBIT);
        var below = OrbitalPlanner.targetApsis(before, 0, SURFACE - 10_000, MU, SOI);
        assertEquals(AltitudeFailure.BELOW_SURFACE, below.failure());
        assertNull(below.burn());

        var moon = SYSTEM.body(OrbitalSystem.MOON);
        double soi = SYSTEM.sphereOfInfluence(moon.id());
        var lunarOrbit = new Orbit(moon.id(), OrbitElements.fromSemiMajorAxis(soi + 10, 0, 0, 0, 0, 0, 0));
        var lunarConic = new OrbitalMapOrbits(SYSTEM, lunarOrbit);
        var outside = OrbitalPlanner.targetApsis(lunarConic, 0, soi + 20, moon.gravitationalParameter(), soi);
        assertEquals(AltitudeFailure.OUTSIDE_SOI, outside.failure());
        assertNull(outside.burn());
        var circle = OrbitalPlanner.circularize(lunarConic, 0, moon.gravitationalParameter(), soi);
        assertEquals(AltitudeFailure.OUTSIDE_SOI, circle.failure());
        assertNull(circle.burn());
    }

    @Test
    public void rejectsAnApsisUnreachableAlongTheVelocityAndBurnsOverTheComponentLimit() {
        var source = orbit(170_000, 0.2, 0, 0, 0, 0);
        var before = new OrbitalMapOrbits(SYSTEM, source);
        double seconds = source.elements().period(MU) / 4;
        double radius = before.relative(seconds).position().length();
        var unreachable = OrbitalPlanner.targetApsis(before, seconds, radius - 100, MU, SOI);
        assertEquals(AltitudeFailure.UNREACHABLE, unreachable.failure());
        assertNull(unreachable.burn());

        var flyby = new Orbit(OrbitalSystem.MOTHER_PLANET, new OrbitElements(150_000 * 10_001.0, 10_000, 0, 0, 0, 0, 0));
        var flybyConic = new OrbitalMapOrbits(SYSTEM, flyby);
        var costlyApsis = OrbitalPlanner.targetApsis(flybyConic, 0, 180_000, MU, SOI);
        assertEquals(AltitudeFailure.DELTA_V_LIMIT, costlyApsis.failure());
        assertNull(costlyApsis.burn());
        var costlyCircle = OrbitalPlanner.circularize(flybyConic, 0, MU, SOI);
        assertEquals(AltitudeFailure.DELTA_V_LIMIT, costlyCircle.failure());
        assertNull(costlyCircle.burn());
    }

    @Test
    public void plansAWindowAndFindsTheMoonEncounterAfterPatchingTheOrbit() {
        var moon = SYSTEM.body(OrbitalSystem.MOON);
        var window = OrbitalPlanner.hohmann(SYSTEM, LOW_ORBIT, moon.orbit(), 0, OrbitalPlanner.NODE_LEAD_SECONDS);
        assertNotNull(window);
        assertEquals(0, window.currentPhase(), 0);
        assertEquals(97, Math.toDegrees(window.departurePhase()), 1);

        var node = window.node();
        assertEquals(208.7145, node.deltaV().x, 1e-4);
        assertTrue(node.seconds() > OrbitalPlanner.NODE_LEAD_SECONDS);
        Orbit transfer = node.preview(SYSTEM, LOW_ORBIT, 0);
        assertEquals(70_000, transfer.elements().periapsis(), 1e-6);
        assertEquals(360_000, transfer.elements().apoapsis(), 1e-6);

        double end = node.seconds() + OrbitalPlanner.PREDICTION_SECONDS;
        var path = SYSTEM.forecast(transfer, node.seconds(), end);
        var closest = OrbitalPlanner.closestApproach(path, time -> SYSTEM.bodyState(moon.id(), time), node.seconds(), end);
        assertTrue(closest.distance() < SYSTEM.sphereOfInfluence(moon.id()));
        assertTrue(closest.seconds() > node.seconds() + 1_200 && closest.seconds() < node.seconds() + 2_000);
        assertTrue(closest.relativeSpeed() > 0);
        assertEquals(moon.id(), SYSTEM.advance(transfer, node.seconds(), closest.seconds()).center());
        assertTrue(closest.distance() < moon.radius());
        var surface = OrbitalPlanner.surfaceContact(path, time -> SYSTEM.bodyState(moon.id(), time),
                node.seconds(), closest, moon.radius());
        assertEquals(moon.radius(), surface.distance(), 0.001);
        assertTrue(surface.seconds() < closest.seconds());
    }

    @Test
    public void targetsAnInnerProgradeFlybyAtEachMoonSpacing() {
        for (double axis : new double[]{220_000, 360_000, 600_000}) {
            assertMoonTransfer(OrbitalSystem.withMoonOrbit(OrbitElements.fromSemiMajorAxis(axis, 0, 0, 0, 0, 0, 0)), 0);
        }
    }

    @Test
    public void targetsAnInnerProgradeFlybyOfAnInclinedEccentricMoon() {
        assertMoonTransfer(OrbitalSystem.withMoonOrbit(
                OrbitElements.fromSemiMajorAxis(360_000, 0.05, Math.toRadians(0.8), 0.9, 1.2, 2, 0)), 0);
    }

    @Test
    public void usesTheNextWindowWhenTheAdjustedDepartureFallsBeforeTheLeadTime() {
        var system = OrbitalSystem.withMoonOrbit(OrbitElements.fromSemiMajorAxis(
                600_000, 0.048436, 0.016327, 3.387757, 0.823255, 0.5012, 0));
        assertMoonTransfer(system, 11_896.98);
    }

    @Test
    public void aOnePercentUnderburnStillClearsTheMoon() {
        var moon = SYSTEM.body(OrbitalSystem.MOON);
        var window = OrbitalPlanner.hohmann(SYSTEM, LOW_ORBIT, moon, moon.radius() + ENCOUNTER_ALTITUDE, 0, 3);
        assertNotNull(window);
        var node = window.node();
        var reduced = new ManeuverNode(node.seconds(), node.deltaV().scale(0.99));
        var preview = previewMoonTransfer(SYSTEM, reduced, 0);
        assertTrue(moonPeriapsis(preview).altitude() >= ENCOUNTER_ALTITUDE);
        assertNull(preview.impact());
    }

    @Test
    public void rejectsPeriapsisOutsideTheSphereOfInfluence() {
        var moon = SYSTEM.body(OrbitalSystem.MOON);
        assertNull(OrbitalPlanner.hohmann(SYSTEM, LOW_ORBIT, moon, SYSTEM.sphereOfInfluence(moon.id()), 0, 3));
    }

    private static void assertMoonTransfer(OrbitalSystem system, double now) {
        var moon = system.body(OrbitalSystem.MOON);
        double earliest = now + OrbitalPlanner.NODE_LEAD_SECONDS;
        var window = OrbitalPlanner.hohmann(system, LOW_ORBIT, moon, moon.radius() + ENCOUNTER_ALTITUDE, now, earliest);
        assertNotNull(window);
        var node = window.node();
        assertTrue(node.seconds() >= earliest);
        assertTrue(node.deltaV().x > 0);
        assertEquals(0, node.deltaV().y, 0);
        assertEquals(0, node.deltaV().z, 0);

        var preview = previewMoonTransfer(system, node, now);
        assertTrue(preview.markers().stream().anyMatch(marker -> marker.kind() == OrbitalMapForecast.Kind.ENTRY
                && marker.body().equals(moon.id())));
        assertNull(preview.impact());
        var periapsis = moonPeriapsis(preview);
        assertEquals(ENCOUNTER_ALTITUDE, periapsis.altitude(), ENCOUNTER_ALTITUDE * 0.05);
        var moonState = system.relativeState(moon.orbit(), periapsis.seconds());
        var shipState = preview.legs().get(periapsis.leg()).conic().relative(periapsis.seconds());
        var lunarRadius = OrbitalMapOrbits.vector(moonState.position());
        var lunarMotion = lunarRadius.cross(OrbitalMapOrbits.vector(moonState.velocity()));
        assertTrue(shipState.position().cross(shipState.velocity()).dot(lunarMotion) > 0);
        assertTrue(shipState.position().dot(lunarRadius) < 0);
    }

    private static OrbitalMapForecast.Track<ResourceLocation> previewMoonTransfer(
            OrbitalSystem system, ManeuverNode node, double now) {
        var preview = OrbitalMapForecast.calculate(new OrbitalMapOrbits(system, LOW_ORBIT), false,
                OrbitalMapOrbits.maneuver(node), null, now).preview();
        assertNotNull(preview);
        return preview;
    }

    private static OrbitalMapForecast.Marker<ResourceLocation> moonPeriapsis(OrbitalMapForecast.Track<ResourceLocation> preview) {
        return preview.markers().stream().filter(marker -> marker.kind() == OrbitalMapForecast.Kind.PERIAPSIS
                && marker.body().equals(OrbitalSystem.MOON)).findFirst().orElseThrow();
    }

    @Test
    public void appliesProgradeNormalAndRadialAtTheSamePosition() {
        var node = new ManeuverNode(0, new Vec3(30, 20, 10));
        var before = SYSTEM.relativeState(LOW_ORBIT, 0);
        var after = SYSTEM.relativeState(node.preview(SYSTEM, LOW_ORBIT, 0), 0);
        assertEquals(0, before.position().distanceTo(after.position()), 1e-8);
        assertEquals(0, new Vec3(10, 30, 20).distanceTo(after.velocity().subtract(before.velocity())), 1e-8);
    }

    @Test
    public void matchesRandomOrbitPlanesWithoutChangingSpeedOrRadialVelocity() {
        var random = new SplittableRandom(421);
        for (int i = 0; i < 128; i++) {
            double inclination = random.nextDouble(0, 2);
            double difference = Math.toRadians(random.nextDouble(0.5, 30));
            double ascendingNode = random.nextDouble(TAU);
            var source = orbit(random.nextDouble(80_000, 240_000), i % 2 == 0 ? 0 : random.nextDouble(0.1),
                    inclination + difference, ascendingNode, random.nextDouble(TAU), random.nextDouble(TAU));
            var target = orbit(360_000, random.nextDouble(0.1), inclination, ascendingNode,
                    random.nextDouble(TAU), random.nextDouble(TAU));
            double earliest = random.nextDouble(3, 3_600);
            var node = OrbitalPlanner.matchPlane(SYSTEM, source, target, earliest);
            assertNotNull(node);
            assertTrue(node.seconds() >= earliest);
            var matched = node.apply(SYSTEM, source);
            assertTrue(OrbitalPlanner.relativeInclination(matched, target) < Math.toRadians(0.01));

            var before = SYSTEM.relativeState(source, node.seconds());
            var after = SYSTEM.relativeState(matched, node.seconds());
            var radial = before.position().normalize();
            double speed = before.velocity().length();
            assertEquals(speed, after.velocity().length(), 1e-8);
            assertEquals(radial.dot(before.velocity()), radial.dot(after.velocity()), 1e-8);
            assertEquals(0, before.position().distanceTo(after.position()), 1e-7);
            if (source.elements().eccentricity() == 0) {
                double expected = 2 * speed * Math.sin(difference / 2);
                assertEquals(expected, node.deltaV().length(), expected * 1e-6);
            }
        }
    }

    @Test
    public void choosesTheCheaperPlaneCrossingOrTheEarlierOneWithinOnePercent() {
        var target = orbit(360_000, 0, 0, 0, 0, 0);
        for (double eccentricity : new double[]{0, 0.003, 0.08}) {
            var source = orbit(160_000, eccentricity, Math.toRadians(4), 0, 0, -0.2);
            var node = OrbitalPlanner.matchPlane(SYSTEM, source, target, 3);
            assertNotNull(node);
            double anomaly = eccentricity == 0.08 ? Math.PI : 0;
            assertEquals(source.elements().timeAtTrueAnomaly(MU, anomaly, 3), node.seconds(), 1e-8);
        }
        var aligned = orbit(160_000, 0, Math.toRadians(0.009), 0, 0, 0);
        assertNull(OrbitalPlanner.matchPlane(SYSTEM, aligned, target, 3));
    }

    @Test
    public void agreesWithTheClassicalWindowForCircularCoplanarOrbits() {
        double sourceRadius = 160_000;
        double now = 1_234;
        double earliest = now + OrbitalPlanner.NODE_LEAD_SECONDS;
        double sourceMean = 0.7;
        double targetMean = -1.2;
        var source = orbit(sourceRadius, 0, 0, 0, 0, sourceMean);
        for (double targetRadius : new double[]{80_000, 159_999, 160_001, 360_000}) {
            var target = orbit(targetRadius, 0, 0, 0, 0, targetMean);
            var window = OrbitalPlanner.hohmann(SYSTEM, source, target, now, earliest);
            assertNotNull(window);

            double transferAxis = (sourceRadius + targetRadius) / 2;
            double flight = Math.PI * Math.sqrt(transferAxis * transferAxis * transferAxis / MU);
            double sourceRate = Math.sqrt(MU / sourceRadius) / sourceRadius;
            double targetRate = Math.sqrt(MU / targetRadius) / targetRadius;
            double drift = targetRate - sourceRate;
            double phaseAtLead = targetMean - sourceMean + drift * earliest;
            double required = Math.PI - targetRate * flight;
            double remaining = (required - phaseAtLead) * Math.signum(drift);
            double delay = (remaining - Math.floor(remaining / TAU) * TAU) / Math.abs(drift);
            double deltaV = Math.sqrt(MU / sourceRadius) * (Math.sqrt(targetRadius / transferAxis) - 1);
            assertEquals(earliest + delay, window.node().seconds(), 0.1);
            assertEquals(deltaV, window.node().deltaV().x, 0.01);
            assertEquals(0, window.node().deltaV().y, 0);
            assertEquals(0, window.node().deltaV().z, 0);
        }
    }

    @Test
    public void reachesTheTargetRadiusAfterHalfATurnOnNearCircularInclinedOrbits() {
        var source = orbit(160_000, 0.05, 0, 0, 0.9, 0.1);
        var target = orbit(360_000, 0.05, Math.toRadians(0.8), 0.47, 1.8, 1.4);
        double earliest = 3_623;
        var window = OrbitalPlanner.hohmann(SYSTEM, source, target, 3_622, earliest);
        assertNotNull(window);
        var node = window.node();
        assertTrue(node.seconds() >= earliest);
        double synodic = 1 / Math.abs(1 / source.elements().period(MU) - 1 / target.elements().period(MU));
        assertTrue(node.seconds() <= earliest + synodic);

        var transfer = node.apply(SYSTEM, source);
        Vec3 departure = SYSTEM.relativeState(source, node.seconds()).position();
        Vec3 opposite = departure.scale(-1);
        Vec3 periapsis = transfer.elements().periapsisDirection();
        double arrivalAnomaly = Math.atan2(periapsis.cross(opposite).z, periapsis.dot(opposite));
        double arrival = transfer.elements().timeAtTrueAnomaly(MU, arrivalAnomaly, node.seconds());
        assertEquals(SYSTEM.relativeState(target, arrival).position().length(),
                SYSTEM.relativeState(transfer, arrival).position().length(), 1e-4);
        var closest = OrbitalPlanner.closestApproach(time -> SYSTEM.relativeState(transfer, time),
                time -> SYSTEM.relativeState(target, time), node.seconds(), arrival);
        double limit = target.elements().semiMajorAxis() * (Math.sin(Math.toRadians(0.8)) + 0.001);
        assertTrue(closest.distance() <= limit);
    }

    @Test
    public void identifiesWhichTransferLimitWasExceeded() {
        var source = orbit(160_000, 0.1, 0, 0, 0, 0);
        var target = orbit(360_000, 0.1, Math.toRadians(1), 0, 0, 0);
        assertEquals(OrbitalPlanner.TransferEligibility.AVAILABLE, OrbitalPlanner.transferEligibility(source, target));
        assertNotNull(OrbitalPlanner.transferPhase(SYSTEM, source, target, 0));
        var highlyEccentric = orbit(170_000, 0.15, 0, 0, 0, 0);
        assertEquals(OrbitalPlanner.TransferEligibility.SHIP_ECCENTRICITY,
                OrbitalPlanner.transferEligibility(highlyEccentric, target));
        assertEquals(OrbitalPlanner.TransferEligibility.TARGET_ECCENTRICITY,
                OrbitalPlanner.transferEligibility(source, highlyEccentric));
        assertEquals(OrbitalPlanner.TransferEligibility.INCLINATION,
                OrbitalPlanner.transferEligibility(source, orbit(360_000, 0, Math.toRadians(4), 0, 0, 0)));
        assertEquals(OrbitalPlanner.TransferEligibility.DIFFERENT_CENTER,
                OrbitalPlanner.transferEligibility(source, new Orbit(OrbitalSystem.MOON, target.elements())));
        assertNull(OrbitalPlanner.transferPhase(SYSTEM, source, highlyEccentric, 0));
    }

    private static Orbit orbit(double axis, double eccentricity, double inclination, double ascendingNode,
                               double periapsisArgument, double meanAnomaly) {
        return new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(axis, eccentricity, inclination,
                ascendingNode, periapsisArgument, meanAnomaly, 0));
    }

    @Test
    public void reportsDistanceTimeAndRelativeVelocityForTwoMovingObjects() {
        var closest = OrbitalPlanner.closestApproach(time -> new OrbitalState(new Vec3(15 * time, 0, 0), new Vec3(15, 0, 0)),
                time -> new OrbitalState(new Vec3(10 * time + 2, 27, 0), new Vec3(10, 0, 0)), 0, 3_600);
        assertEquals(0.4, closest.seconds(), 0.002);
        assertEquals(27, closest.distance(), 1e-5);
        assertEquals(5, closest.relativeSpeed(), 1e-9);
    }
}
