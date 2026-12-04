package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.junit.Test;

public class OrbitalMapFlightTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();
    private static final CelestialBody MOON = SYSTEM.body(OrbitalSystem.MOON);
    private static final double NOW = 120;

    @Test
    public void showsOnlyTheMarkerForParkedAndRadialShips() {
        var frame = PlanetFrame.atDimension(SYSTEM, MOON, 63, new Vec3(10, 67, 22), NOW);
        var parked = live(MOON, frame.toOrbit(new Vec3(0.49, 0, 0)));
        assertEquals(OrbitalMapShip.FlightStatus.LANDED, parked.status());
        assertNull(parked.orbit());
        assertEquals(parked.sample().state().position(), parked.position(SYSTEM, NOW));

        var radial = live(MOON, new OrbitalState(frame.relativePosition(), frame.up().scale(40)));
        assertEquals(OrbitalMapShip.FlightStatus.RADIAL, radial.status());
        assertNull(radial.orbit());
    }

    @Test
    public void clipsAnAscendingLunarFlightAtItsFirstReturnAndPreviewsAManualBurn() {
        var flight = live(MOON, new OrbitalState(new Vec3(11_980, 0, 0), new Vec3(46, 19, 0)));
        var node = new ManeuverNode(NOW + 5, new Vec3(15, 0, 0));
        var conic = new OrbitalMapOrbits(SYSTEM, flight.orbit());
        var prediction = OrbitalMapForecast.calculate(conic, true, OrbitalMapOrbits.maneuver(node), null, NOW);
        var leg = prediction.coast().legs().getFirst();
        assertTrue(leg.from() > NOW);
        assertTrue(leg.points().stream().allMatch(p -> altitude(p) >= -1e-6));
        assertEquals(0, altitude(leg.points().getFirst()), 1e-6);
        assertEquals(0, altitude(leg.points().getLast()), 1e-6);
        assertTrue(prediction.coast().impact().seconds() > node.seconds());
        assertEquals(leg.points().getLast().position(), prediction.coast().impact().position());
        assertNotNull(prediction.preview());
        assertTrue(prediction.preview().legs().getFirst().points().size() > 1);
        assertEquals(node.seconds(), prediction.preview().from(), 1e-9);
        assertEquals(0, altitude(prediction.preview().legs().getLast().points().getLast()), 1e-6);
        assertTrue(flight.propulsion().isEmpty());
    }

    @Test
    public void liveCircularOrbitUsesTheExistingApproachAndTransferWindow() {
        var home = SYSTEM.body(OrbitalSystem.MOTHER_PLANET);
        var flight = live(home, new OrbitalState(new Vec3(70_000, 0, 0),
                new Vec3(0, Math.sqrt(home.gravitationalParameter() / 70_000), 0)));
        var prediction = OrbitalMapForecast.calculate(new OrbitalMapOrbits(SYSTEM, flight.orbit()), true, null, null, NOW);
        assertNull(prediction.coast().impact());
        assertNotNull(OrbitalMapForecast.closest(prediction.coast(),
                t -> OrbitalMapOrbits.motion(SYSTEM.bodyState(MOON.id(), t)), MOON.radius()));
        var window = OrbitalPlanner.hohmann(SYSTEM, flight.orbit(), MOON.orbit(), NOW,
                NOW + OrbitalPlanner.NODE_LEAD_SECONDS);
        assertNotNull(window);
        assertTrue(window.node().seconds() > NOW);
    }

    @Test
    public void clearAndDisconnectDiscardTheLiveSample() {
        var sample = live(MOON, new OrbitalState(new Vec3(12_015, 0, 0), Vec3.ZERO)).sample();
        ClientOrbitalState.receiveTrajectory(Optional.of(sample));
        assertEquals(sample, ClientOrbitalState.liveShip().sample());
        ClientOrbitalState.receiveTrajectory(Optional.empty());
        assertNull(ClientOrbitalState.liveShip());
        ClientOrbitalState.receiveTrajectory(Optional.of(sample));
        ClientOrbitalState.onDisconnect(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
        assertNull(ClientOrbitalState.liveShip());
    }

    private static OrbitalMapShip live(CelestialBody body, OrbitalState relative) {
        var sample = new FlightTrajectory(UUID.randomUUID(), body.id(), (long) (NOW * 20),
                SYSTEM.bodyState(body.id(), NOW).add(relative));
        return OrbitalMapShip.live(SYSTEM, body, sample);
    }

    private static double altitude(OrbitalMapForecast.Point point) {
        var center = OrbitalMapOrbits.vector(SYSTEM.bodyState(MOON.id(), point.seconds()).position());
        return point.position().subtract(center).length() - MOON.radius();
    }
}
