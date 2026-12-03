package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class OrbitalTimeWarpTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();

    @Test
    public void allowsGroundLandedSeatAndRegionalCoast() {
        assertEquals(OrbitalTimeWarp.Position.GROUND,
                OrbitalTimeWarp.eligiblePosition(false, false, false, false, true, false));
        assertEquals(OrbitalTimeWarp.Position.LANDED,
                OrbitalTimeWarp.eligiblePosition(false, false, true, true, false, true));
        assertEquals(OrbitalTimeWarp.Position.ORBIT,
                OrbitalTimeWarp.eligiblePosition(true, true, true, false, false, false));
    }

    @Test
    public void rejectsAirbornePlayersAndShipsAndRequiresASeatOnLandedShips() {
        assertNull(OrbitalTimeWarp.eligiblePosition(false, false, false, false, false, false));
        assertNull(OrbitalTimeWarp.eligiblePosition(false, false, true, true, false, false));
        assertNull(OrbitalTimeWarp.eligiblePosition(false, false, true, false, true, true));
        assertNull(OrbitalTimeWarp.eligiblePosition(false, false, false, true, true, false));
    }

    @Test
    public void orbitalSpaceRequiresAShipAndARegionEvenWhenOnABlock() {
        assertNull(OrbitalTimeWarp.eligiblePosition(true, true, false, false, true, false));
        assertNull(OrbitalTimeWarp.eligiblePosition(true, false, true, true, false, false));
    }

    @Test
    public void stepsThroughEveryRateInBothDirections() {
        int[] expected = { 1, 2, 3, 4, 5, 10, 50, 100, 1_000, 10_000, 100_000 };
        int gear = 0;
        for (int rate : expected) {
            assertEquals(rate, OrbitalTimeWarp.multiplier(gear));
            assertEquals(rate >= 2 && rate <= 4, OrbitalTimeWarp.isPhysicalGear(gear));
            gear = OrbitalTimeWarp.shiftedGear(gear, 1);
        }
        assertEquals(100_000, OrbitalTimeWarp.multiplier(gear));
        for (int i = expected.length - 1; i >= 0; i--) {
            assertEquals(expected[i], OrbitalTimeWarp.multiplier(gear));
            gear = OrbitalTimeWarp.shiftedGear(gear, -1);
        }
        assertEquals(1, OrbitalTimeWarp.multiplier(gear));
    }

    @Test
    public void fallsBackToFourTimesWhenVanillaAllowsPhysicalWarp() {
        assertEquals(4, OrbitalTimeWarp.multiplier(OrbitalTimeWarp.fallbackGear(true)));
        assertEquals(1, OrbitalTimeWarp.multiplier(OrbitalTimeWarp.fallbackGear(false)));
    }

    @Test
    public void pausesOnlyWhenClosingOnTheHandoffWithinTwoGameSeconds() {
        assertFalse(OrbitalTimeWarp.approachingHandoff(200.01, 100));
        assertTrue(OrbitalTimeWarp.approachingHandoff(200, 100));
        assertTrue(OrbitalTimeWarp.approachingHandoff(0, 100));
        assertTrue(OrbitalTimeWarp.approachingHandoff(-10, 100));
        assertFalse(OrbitalTimeWarp.approachingHandoff(1, 0));
        assertFalse(OrbitalTimeWarp.approachingHandoff(1, -100));
    }

    @Test
    public void restoresTheOriginalFractionalTickRateAcrossPhysicalGears() {
        var two = OrbitalTimeWarp.TickRateOverride.apply(null, 27.5F, 2);
        assertEquals(40, two.applied(), 0);
        var four = OrbitalTimeWarp.TickRateOverride.apply(two, 40, 4);
        assertEquals(80, four.applied(), 0);
        assertEquals(27.5F, four.restore(80), 0);
    }

    @Test
    public void releasesAnExternalTickRateChangeAndKeepsTheSameValue() {
        var three = OrbitalTimeWarp.TickRateOverride.apply(null, 27.5F, 3);
        assertTrue(three.owns(60));
        assertEquals(27.5F, three.restore(60), 0);
        assertFalse(three.owns(32));
        assertEquals(32, three.restore(32), 0);
        var next = OrbitalTimeWarp.TickRateOverride.apply(null, 32, 2);
        assertEquals(32, next.restore(40), 0);
    }

    @Test
    public void stopsOnTheLastTickStrictlyBeforeAnEvent() {
        assertEquals(19, OrbitalTimeWarp.stepBefore(40, 100_000, 3.0));
        assertEquals(20, OrbitalTimeWarp.stepBefore(40, 100_000, 3.025));
        assertEquals(1, OrbitalTimeWarp.stepBefore(40, 100_000, 2.05));
        assertEquals(1, OrbitalTimeWarp.stepBefore(40, 100_000, 1.5));
    }

    @Test
    public void findsAnEncounterEntirelyBetweenTheSamples() {
        var approach = new OrbitalTimeWarp.Proximity(
                time -> new OrbitalState(new Vec3(950 + 20 * time * time, 0, 0), new Vec3(40 * time, 0, 0)),
                1_000, 20, 40);
        // Enters the sphere earlier, then slows to the entry limit at -0.5 s.
        assertEquals(-0.5, approach.firstInside(-3, 3), 0.001);
    }

    @Test
    public void aFastFlybyDoesNotStopWarp() {
        var approach = new OrbitalTimeWarp.Proximity(
                time -> new OrbitalState(new Vec3(1_420 * time, 0, 0), new Vec3(1_420, 0, 0)),
                1_000, 40, 0);
        assertEquals(Double.POSITIVE_INFINITY, approach.firstInside(-2, 2), 0);
    }

    @Test
    public void detectsDescentOnTheLegAfterASphereOfInfluenceChange() {
        var mother = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, 0));
        var moon = new Orbit(OrbitalSystem.MOON,
                OrbitElements.fromSemiMajorAxis(14_000, 0.13, 0, 0, 0, Math.PI, 100));
        double mu = SYSTEM.body(moon.center()).gravitationalParameter();
        double to = 100 + moon.elements().period(mu);
        var radii = Map.of(mother.center(), 65_000.0, moon.center(), 13_000.0);
        double event = OrbitalTimeWarp.firstDescent(SYSTEM, List.of(mother, moon), radii, Vec3.ZERO, 0, to);
        assertTrue(event > 100 && event < to);
        var state = SYSTEM.relativeState(moon, event);
        assertEquals(13_000, state.position().length(), 1e-7);
        assertTrue(state.position().dot(state.velocity()) < 0);
        assertTrue(SYSTEM.relativeState(moon, to).position().length() > 13_000);
    }

    @Test
    public void detectsAnOffsetRegionalMemberDescendingWhileTheOriginStaysAboveTheShell() {
        var reference = new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(65_200, 0, 0, 0, 0, 0, 0));
        double period = reference.elements().period(SYSTEM.body(reference.center()).gravitationalParameter());
        var radii = Map.of(reference.center(), 65_000.0);
        assertEquals(Double.POSITIVE_INFINITY,
                OrbitalTimeWarp.firstDescent(SYSTEM, List.of(reference), radii, Vec3.ZERO, 0, period), 0);

        Vec3 offset = new Vec3(300, 0, 0);
        double event = OrbitalTimeWarp.firstDescent(SYSTEM, List.of(reference), radii, offset, 0, period);
        assertTrue(event > 0 && event < period / 2);
        assertEquals(65_000, SYSTEM.relativeState(reference, event).position().add(offset).length(), 0.01);
    }
}
