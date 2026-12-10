package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.List;
import org.junit.Test;

public class OrbitalMapNodeMarkerTest {
    private static final double NOW = 37;
    private static final OrbitVector REFERENCE = OrbitVector.NORTH;
    private static final OrbitalMapOrbits ORBIT = new OrbitalMapOrbits(OrbitalSystem.legacy(),
            new Orbit(OrbitalSystem.MOTHER_PLANET, OrbitElements.fromSemiMajorAxis(130_000, 0.17, 0.56, 0.4, 0.7, -1.1, 0)));

    @Test
    public void namesMarkersClippedByTheBurnAtTheEndOfTheIncomingTrack() {
        var coast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(), REFERENCE, NOW).coast();
        assertEquals(4, coast.markers().size());
        for (var marker : coast.markers()) {
            var burn = new Burn(marker.seconds(), OrbitVector.ZERO);
            var forecast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(burn), REFERENCE, NOW);

            assertFalse(forecast.departure().markers().contains(marker));
            assertEquals(OrbitalMapNodeMarker.of(marker.kind()),
                    OrbitalMapNodeMarker.placements(forecast, REFERENCE).get(burn));
        }
    }

    @Test
    public void onlyNamesNodesWithinHalfASecondOnEitherSideOfAMarker() {
        var coast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(), REFERENCE, NOW).coast();
        double ap = coast.markers().stream().filter(marker -> marker.kind() == Kind.APOAPSIS).findFirst().orElseThrow().seconds();
        for (double direction : new double[]{-1, 1}) {
            var near = new Burn(ap + 0.5 * direction, OrbitVector.ZERO);
            var far = new Burn(ap + 0.51 * direction, OrbitVector.ZERO);
            var nearForecast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(near), REFERENCE, NOW);
            var farForecast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(far), REFERENCE, NOW);

            assertEquals(OrbitalMapNodeMarker.APOAPSIS, OrbitalMapNodeMarker.placements(nearForecast, REFERENCE).get(near));
            assertNull(OrbitalMapNodeMarker.placements(farForecast, REFERENCE).get(far));
        }
    }

    @Test
    public void recalculatesLaterMarkerNamesAfterChangingAnEarlierBurn() {
        var first = new Burn(NOW + 80, new OrbitVector(30, 0, 0));
        var firstForecast = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(first), REFERENCE, NOW);
        double pe = firstForecast.nodes().getFirst().after().markers().stream()
                .filter(marker -> marker.kind() == Kind.PERIAPSIS).findFirst().orElseThrow().seconds();
        var second = new Burn(pe, OrbitVector.ZERO);
        var original = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(first, second), REFERENCE, NOW);
        var changed = new Burn(first.seconds(), new OrbitVector(30, 0, 90));
        var updated = OrbitalMapForecast.calculatePlan(ORBIT, true, List.of(changed, second), REFERENCE, NOW);

        assertEquals(OrbitalMapNodeMarker.PERIAPSIS, OrbitalMapNodeMarker.placements(original, REFERENCE).get(second));
        assertEquals(2, updated.nodes().size());
        assertNull(OrbitalMapNodeMarker.placements(updated, REFERENCE).get(second));
    }
}
