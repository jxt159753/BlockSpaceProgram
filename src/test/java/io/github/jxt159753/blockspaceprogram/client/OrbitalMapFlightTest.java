package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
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

    @Test
    public void circularOrbitMovesSmoothlyWithAClockAheadOfOrBehindTheSamples() {
        var orbit = new Orbit(MOON.id(), new OrbitElements(13_000, 0, 0.3, 1, 0, 0.4, NOW));
        for (double clockOffset : new double[] {-0.3, 0.3}) {
            var marker = new OrbitalMapMarker(circularSample(orbit, NOW));
            OrbitVector previous = null;
            for (int frame = 0; frame <= 600; frame++) {
                double frameSeconds = frame / 60.0;
                double truth = NOW + frameSeconds;
                double now = truth + clockOffset;
                if (frame > 0 && frame % 12 == 0) {
                    marker.retarget(circularSample(orbit, truth), now, frameSeconds);
                }
                var displayed = marker.position(now, frameSeconds);
                assertEquals(0, displayed.subtract(absolutePosition(orbit, now)).length(), 1e-6);
                if (previous != null) {
                    double actualStep = absolutePosition(orbit, truth).subtract(absolutePosition(orbit, truth - 1 / 60.0)).length();
                    assertTrue(displayed.subtract(previous).length() <= 1.5 * actualStep);
                }
                previous = displayed;
            }
        }
    }

    private static OrbitalMapMarker.Sample circularSample(Orbit orbit, double seconds) {
        var trajectory = new FlightTrajectory(UUID.randomUUID(), MOON.id(), Math.round(seconds * 20),
                SYSTEM.absoluteState(orbit, seconds));
        return OrbitalMapShip.live(SYSTEM, MOON, trajectory).markerSample();
    }

    private static OrbitVector absolutePosition(Orbit orbit, double seconds) {
        return OrbitalMapOrbits.vector(SYSTEM.absoluteState(orbit, seconds).position());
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
