package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Marker;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Test;

public class OrbitalMapDragTest {
    private static final Burn SELECTED = new Burn(25, new OrbitVector(20, 0, 0));
    private static final OrbitalMapOrbits ORBIT = orbit(0);

    @Test
    public void firstNodeMovesAlongTheWholeCoastFromTheForecastStart() {
        var path = OrbitalMapDrag.start(ORBIT, true, List.of(SELECTED), SELECTED, OrbitVector.NORTH, 9);
        assertNotNull(path);
        assertNull(path.parent());
        assertEquals(9, path.track().from(), 0);
        assertEquals(9 + ORBIT.period(), path.track().to(), 1e-9);
    }

    @Test
    public void retainingAnExpiredNodeGivesTheSameCoastAsDeletingIt() {
        var expired = new Burn(5, new OrbitVector(15, 0, 0));
        var retained = OrbitalMapDrag.start(ORBIT, true, List.of(expired, SELECTED), SELECTED, OrbitVector.NORTH, 9);
        var deleted = OrbitalMapDrag.start(ORBIT, true, List.of(SELECTED), SELECTED, OrbitVector.NORTH, 9);
        assertNotNull(retained);
        assertEquals(deleted, retained);
    }

    @Test
    public void completedNodeStaysInThePlanButDoesNotChangeTheDragTrack() {
        var completed = new Burn(18, new OrbitVector(15, 0, 0));
        var plan = new ManeuverPlan();
        plan.setBurns(List.of(completed, SELECTED), null, null);
        plan.recordPhase(completed, Phase.COMPLETE);

        var path = OrbitalMapDrag.start(ORBIT, true, plan.pendingBurns(), SELECTED, OrbitVector.NORTH, 9);
        assertEquals(List.of(completed, SELECTED), plan.burns());
        assertNotNull(path);
        assertNull(path.parent());
        assertEquals(9, path.track().from(), 0);
    }

    @Test
    public void usesTheLastEffectivePredecessorAndItsMarkers() {
        var expired = new Burn(5, new OrbitVector(-200, 0, 0));
        var atStart = new Burn(9, new OrbitVector(15, 0, 0));
        var last = new Burn(18, new OrbitVector(10, 15, 0));
        var pending = List.of(expired, atStart, last, SELECTED, new Burn(30, OrbitVector.ZERO));
        var path = OrbitalMapDrag.start(ORBIT, true, pending, SELECTED, OrbitVector.NORTH, 9);
        var expected = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(atStart, last), OrbitVector.NORTH, 9);
        assertNotNull(path);
        assertEquals(last, path.parent());
        assertEquals(List.of(atStart, last), expected.nodes().stream().map(OrbitalMapForecast.Node::burn).toList());
        assertEquals(expected.nodes().getLast().after(), path.track());
        assertEquals(18, path.track().from(), 0);
        assertTrue(path.track().to() > 30);
        assertEquals(Set.of(Kind.APOAPSIS, Kind.PERIAPSIS, Kind.ASCENDING, Kind.DESCENDING),
                path.track().markers().stream().map(Marker::kind).collect(Collectors.toSet()));
    }

    @Test
    public void usesTheOrbitEpochWhenItIsLaterThanTheClock() {
        var orbit = orbit(10);
        var beforeEpoch = new Burn(5, new OrbitVector(-200, 0, 0));
        var coast = OrbitalMapDrag.start(orbit, true, List.of(beforeEpoch, SELECTED), SELECTED, OrbitVector.NORTH, 4);
        assertNotNull(coast);
        assertNull(coast.parent());
        assertEquals(10, coast.track().from(), 0);

        var atEpoch = new Burn(10, new OrbitVector(15, 0, 0));
        var path = OrbitalMapDrag.start(orbit, true, List.of(beforeEpoch, atEpoch, SELECTED), SELECTED, OrbitVector.NORTH, 4);
        assertNotNull(path);
        assertEquals(atEpoch, path.parent());
        assertEquals(10, path.track().from(), 0);
    }

    @Test
    public void cannotSkipAPrecedingBurnBeyondImpact() {
        var deorbit = new Burn(10, new OrbitVector(-200, 0, 0));
        var unreachable = new Burn(500, OrbitVector.ZERO);
        var selected = new Burn(600, OrbitVector.ZERO);
        var pending = List.of(new Burn(5, OrbitVector.ZERO), deorbit, unreachable, selected);
        var path = OrbitalMapDrag.start(ORBIT, true, pending, unreachable, OrbitVector.NORTH, 9);
        assertNotNull(path);
        assertNotNull(path.track().impact());
        assertTrue(path.track().to() < unreachable.seconds());
        assertNull(OrbitalMapDrag.start(ORBIT, true, pending, selected, OrbitVector.NORTH, 9));
    }

    @Test
    public void appliesTheLeadTimeAndFourHourHorizonToAnIsolatedNode() {
        var window = OrbitalMapDrag.window(List.of(SELECTED), SELECTED, 9);
        assertEquals(12, window.earliest(), 0);
        assertEquals(14_409, window.latest(), 0);
    }

    @Test
    public void allowsExactlyOneSecondOfSeparationOnEitherSide() {
        var burns = List.of(new Burn(20, OrbitVector.ZERO), SELECTED, new Burn(30, OrbitVector.ZERO));
        var window = OrbitalMapDrag.window(burns, SELECTED, 9);
        assertTrue(window.includes(21));
        assertTrue(window.includes(29));
        assertFalse(window.includes(Math.nextDown(21.0)));
        assertFalse(window.includes(Math.nextUp(29.0)));
    }

    private static OrbitalMapOrbits orbit(double epoch) {
        var elements = OrbitElements.fromSemiMajorAxis(70_000, 0, 0, 0, 0, 0, epoch);
        return new OrbitalMapOrbits(OrbitalSystem.legacy(), new Orbit(OrbitalSystem.MOTHER_PLANET, elements));
    }
}
