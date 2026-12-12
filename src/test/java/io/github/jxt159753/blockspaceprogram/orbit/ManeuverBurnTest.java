package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion.Drive;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion.Group;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.Test;

public class ManeuverBurnTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();
    private static final ManeuverNode NODE = new ManeuverNode(2.025, new Vec3(10, 0, 0));
    private static final Drive ELECTRIC = new Drive(20, 0, 0, 20 / (9.80665 * 2_000));
    private static final Map<ResourceLocation, Double> DESCENT_RADII = Map.of(OrbitalSystem.MOTHER_PLANET, 65_000.0);
    private static final ManeuverNode REENTRY = new ManeuverNode(40, new Vec3(-0.5, 0, 0));

    @Test
    public void catchesTheFirstDescentOnBothSidesOfTheImpulse() {
        var earlyShip = reentryShip(65_001, REENTRY);
        var lateShip = reentryShip(65_004, REENTRY);
        var earlyBurn = reentryDrive(20, 100).startBurn();
        var lateBurn = reentryDrive(20, 100).startBurn();
        var segment = lateBurn.nextSegment(0.5, 0.05);
        double impulse = REENTRY.seconds() + segment.seconds() / 2;

        var early = ManeuverBurn.advance(SYSTEM, earlyShip, REENTRY, earlyBurn, 800, 801, ManeuverBurnTest::coastToDescent);
        var late = ManeuverBurn.advance(SYSTEM, lateShip, REENTRY, lateBurn, 800, 801, ManeuverBurnTest::coastToDescent);
        assertNotNull(early);
        assertNotNull(late);
        assertDescent(early, 40.010);
        assertDescent(late, 40.040);
        assertSame(earlyShip.orbit(), early.orbit());
        assertEquals(REENTRY.apply(SYSTEM, lateShip.orbit(), impulse, 1), late.orbit());
        assertEquals(0, early.progress().deltaV(), 0);
        assertEquals(0.5, late.progress().deltaV(), 0);
        assertEquals(20, earlyBurn.remainingFuel(), 0);
        assertEquals(100, earlyBurn.remainingElectric(), 0);
        assertEquals(20 - 2 * segment.seconds(), lateBurn.remainingFuel(), 1e-10);
        assertEquals(100 - 500 * segment.seconds(), lateBurn.remainingElectric(), 1e-10);
        assertEquals(early.descent().seconds(), forecastDescent(earlyShip), 1e-9);
        assertEquals(late.descent().seconds(), forecastDescent(lateShip), 1e-9);
    }

    @Test
    public void descentAtTheImpulseKeepsTheIncomingVelocityAndResources() {
        var burn = reentryDrive(20, 100).startBurn();
        double impulse = REENTRY.seconds() + burn.nextSegment(0.5, 0.05).seconds() / 2;
        var body = SYSTEM.body(OrbitalSystem.MOTHER_PLANET);
        var velocity = new Vec3(-100, 710, 0);
        var atImpulse = new OrbitalState(new Vec3(65_000, 0, 0), velocity);
        double mu = body.gravitationalParameter();
        var incoming = OrbitElements.fromState(mu, atImpulse, impulse).stateAt(mu, 40);
        var orbit = new Orbit(body.id(), OrbitElements.fromState(mu, incoming, 40));
        var ship = reentryShip(orbit, REENTRY);

        var outcome = ManeuverBurn.advance(SYSTEM, ship, REENTRY, burn, 800, 801, ManeuverBurnTest::coastToDescent);
        assertNotNull(outcome);
        assertDescent(outcome, impulse);
        assertEquals(impulse, outcome.descent().seconds(), 1e-9);
        assertEquals(0, velocity.distanceTo(outcome.descent().state(SYSTEM).velocity()), 1e-7);
        assertEquals(0, burn.result().seconds(), 0);
        assertEquals(100, burn.remainingElectric(), 0);
    }

    @Test
    public void continuousBurnStopsAtTheSameDescentDuringWarpAndNormalTicks() {
        var normal = descendingBurn(1);
        var warped = descendingBurn(100);
        assertSameFlight(normal, warped);
        assertEquals(normal.outcome().descent().seconds(), warped.outcome().descent().seconds(), 1e-9);
        assertTrue(normal.seconds() > 0.1);
        assertTrue(normal.outcome().progress().deltaV() < 8);
    }

    @Test
    public void electricTrialMatchesAtOneAndOneHundredTimesClockRate() {
        var normal = run(1, false, NODE);
        var warped = run(100, false, NODE);
        for (var result : List.of(normal, warped)) {
            assertEquals(OrbitalSavedData.ManeuverResult.INSUFFICIENT_ELECTRICITY, result.outcome().failure());
            assertEquals(2.025, result.outcome().progress().startedAt(), 0);
            assertEquals(120.230, result.seconds(), 1e-8);
            assertEquals(5.952883, result.outcome().progress().deltaV(), 5e-7);
            assertEquals(3.877400, result.fuel(), 5e-7);
            assertEquals(0, result.electric(), 0);
        }
        var cutoff = SYSTEM.relativeState(normal.outcome().orbit(), 122.255);
        assertEquals(0, cutoff.position().distanceTo(new Vec3(102_091.087, 63_310.536, 0)), 0.002);
        assertEquals(0, cutoff.velocity().distanceTo(new Vec3(-285.894, 467.040, 0)), 0.002);
        assertSameFlight(normal, warped);
    }

    @Test
    public void resumesTheSameBurnFromSerializedProgressAndStopsAtTheRequestedDeltaV() {
        var node = new ManeuverNode(NODE.seconds(), new Vec3(5, 0, 0));
        var uninterrupted = run(1, false, node);
        var resumed = run(100, true, node);
        assertNull(resumed.outcome().failure());
        assertEquals(5, resumed.outcome().progress().deltaV(), 0);
        assertTrue(resumed.electric() > 0);
        assertSameFlight(uninterrupted, resumed);
    }

    private static Trial run(int rate, boolean restart, ManeuverNode node) {
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(120_000, 0, 0, 0, 0, 0, 0));
        var ship = new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag(),
                Optional.of(node));
        double seconds = 0;
        double fuel = 4;
        double electric = 36_069_000;
        long tick = 0;
        while (tick < 3_000) {
            long nextTick = tick + rate;
            if (nextTick / 20.0 > node.seconds()) {
                var burn = new VacuumPropulsion(400 + fuel, fuel, electric,
                        List.of(new Group(0, fuel, new Drive(0, 0, 0, 0), ELECTRIC, 300_000))).startBurn();
                var outcome = ManeuverBurn.advance(SYSTEM, ship, node, burn, tick, nextTick,
                        (orbiting, from, to) -> new OrbitalDescent.Propagation(SYSTEM.advance(orbiting, from, to), null));
                assertNotNull(outcome);
                var portion = burn.result();
                seconds += portion.seconds();
                fuel *= portion.remainingFuelFractions().get(0);
                electric = burn.remainingElectric();
                if (outcome.finished()) {
                    return new Trial(outcome, seconds, fuel, electric);
                }
                var resources = new CompoundTag();
                resources.putDouble("fuel", fuel);
                resources.putDouble("electric", electric);
                ship = ship.afterBurn(outcome, resources);
                if (restart && nextTick == 1_200) {
                    var tag = OrbitingShip.CODEC.encodeStart(NbtOps.INSTANCE, ship).getOrThrow();
                    var loaded = OrbitingShip.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
                    assertEquals(outcome.progress(), loaded.maneuverProgress().orElseThrow());
                    ship = loaded;
                    fuel = ship.shipData().getDouble("fuel");
                    electric = ship.shipData().getDouble("electric");
                }
            }
            tick = nextTick;
        }
        throw new AssertionError("Burn did not finish");
    }

    private static void assertSameFlight(Trial expected, Trial actual) {
        assertEquals(expected.seconds(), actual.seconds(), 1e-8);
        assertEquals(expected.outcome().progress().deltaV(), actual.outcome().progress().deltaV(), 1e-8);
        assertEquals(expected.fuel(), actual.fuel(), 1e-10);
        assertEquals(expected.electric(), actual.electric(), 1e-5);
        var left = SYSTEM.relativeState(expected.outcome().orbit(), 125);
        var right = SYSTEM.relativeState(actual.outcome().orbit(), 125);
        assertEquals(0, left.position().distanceTo(right.position()), 1e-6);
        assertEquals(0, left.velocity().distanceTo(right.velocity()), 1e-8);
    }

    private static Trial descendingBurn(int step) {
        var node = new ManeuverNode(40, new Vec3(-8, 0, 0));
        var ship = reentryShip(65_018, node);
        double fuel = 20;
        double electric = 500;
        double seconds = 0;
        for (long tick = 800; tick < 900; tick += step) {
            var burn = reentryDrive(fuel, electric).startBurn();
            var outcome = ManeuverBurn.advance(SYSTEM, ship, node, burn, tick, tick + step, ManeuverBurnTest::coastToDescent);
            assertNotNull(outcome);
            seconds += burn.result().seconds();
            fuel = burn.remainingFuel();
            electric = burn.remainingElectric();
            if (outcome.finished()) {
                assertDescent(outcome, 40.18);
                return new Trial(outcome, seconds, fuel, electric);
            }
            ship = ship.afterBurn(outcome, new CompoundTag());
        }
        throw new AssertionError("Burn did not reach the descent shell");
    }

    private static void assertDescent(ManeuverBurn.Outcome outcome, double seconds) {
        assertTrue(outcome.finished());
        assertNull(outcome.failure());
        var descent = outcome.descent();
        assertNotNull(descent);
        assertEquals(seconds, descent.seconds(), 0.001);
        var state = descent.state(SYSTEM);
        assertEquals(65_000, state.position().length(), 1e-7);
        assertTrue(state.position().dot(state.velocity()) < 0);
    }

    private static OrbitalDescent.Propagation coastToDescent(Orbit orbit, double from, double to) {
        return OrbitalDescent.advance(SYSTEM, orbit, from, to, DESCENT_RADII, (before, after) -> {});
    }

    private static double forecastDescent(OrbitingShip ship) {
        var time = new double[] {Double.POSITIVE_INFINITY};
        var outcome = ManeuverBurn.advance(SYSTEM, ship, REENTRY, reentryDrive(20, 100).startBurn(), 800, 801,
                (orbit, from, to) -> {
                    var legs = SYSTEM.conics(orbit, from, to);
                    time[0] = OrbitalTimeWarp.firstDescent(SYSTEM, legs, DESCENT_RADII, Vec3.ZERO, from, to);
                    return Double.isFinite(time[0]) ? null : new OrbitalDescent.Propagation(legs.getLast(), null);
                });
        assertNull(outcome);
        return time[0];
    }

    private static OrbitingShip reentryShip(double radius, ManeuverNode node) {
        var body = SYSTEM.body(OrbitalSystem.MOTHER_PLANET);
        var state = new OrbitalState(new Vec3(radius, 0, 0), new Vec3(-100, 710, 0));
        return reentryShip(new Orbit(body.id(), OrbitElements.fromState(body.gravitationalParameter(), state, 40)), node);
    }

    private static OrbitingShip reentryShip(Orbit orbit, ManeuverNode node) {
        return new OrbitingShip(UUID.randomUUID(), orbit, new Quaterniond(), Vec3.ZERO, new CompoundTag(), Optional.of(node));
    }

    private static VacuumPropulsion reentryDrive(double fuel, double electric) {
        return new VacuumPropulsion(980 + fuel, fuel, electric,
                List.of(new Group(0, fuel, new Drive(0, 0, 0, 0), new Drive(10_000, 0, 0, 2), 500)));
    }

    private record Trial(ManeuverBurn.Outcome outcome, double seconds, double fuel, double electric) {}
}
