package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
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
        var prediction = OrbitalMapForecast.calculate(SYSTEM, flight.orbit(), true, node, null, null, NOW);
        assertTrue(prediction.coast().from() > NOW);
        assertTrue(prediction.coast().positions().stream().allMatch(p -> p.length() >= MOON.radius() - 1e-6));
        assertEquals(MOON.radius(), prediction.coast().positions().getFirst().length(), 1e-6);
        assertEquals(MOON.radius(), prediction.impact().position().length(), 1e-6);
        assertEquals(prediction.impact().position().length(), prediction.coast().positions().getLast().length(), 1e-6);
        assertTrue(prediction.impact().seconds() > node.seconds());
        assertNotNull(prediction.preview());
        assertTrue(prediction.preview().positions().size() > 1);
        assertEquals(node.seconds(), prediction.preview().from(), 1e-9);
        assertEquals(MOON.radius(), prediction.preview().positions().getLast().length(), 1e-6);
        assertTrue(flight.propulsion().isEmpty());
    }

    @Test
    public void liveCircularOrbitUsesTheExistingApproachAndTransferWindow() {
        var home = SYSTEM.body(OrbitalSystem.MOTHER_PLANET);
        var flight = live(home, new OrbitalState(new Vec3(70_000, 0, 0),
                new Vec3(0, Math.sqrt(home.gravitationalParameter() / 70_000), 0)));
        var prediction = OrbitalMapForecast.calculate(SYSTEM, flight.orbit(), true, null, MOON, null, NOW);
        assertNull(prediction.impact());
        assertNotNull(prediction.approach());
        assertNotNull(prediction.window());
        assertTrue(prediction.window().node().seconds() > NOW);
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
}
