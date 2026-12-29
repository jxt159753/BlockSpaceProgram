package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.text;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.LandingReport;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.PixelRect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Contact;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Coordinates;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Data;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Frame;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Mark;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.MarkerTrack;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalState;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.junit.Test;

public class OrbitalMapImpactMarkerTest {
    private static final OrbitalSystem SYSTEM = OrbitalSystem.legacy();
    private static final UUID SHIP = new UUID(0x6100000100000000L, 0);
    private static final UUID TARGET = new UUID(0x6100000200000000L, 0);
    private static final Vec3 VELOCITY = new Vec3(-100, 710, 0);

    @Test
    public void impactIsPickableAtTheEndpointWithoutAShortLabel() {
        var forecast = forecast(VELOCITY, false, null);
        var end = endpoint(forecast.coast());
        for (double zoom : new double[]{40_000, 80_000, 160_000}) {
            var view = view(end, zoom);
            var frame = frame(view, data(forecast, null, List.of()));
            frame.layoutLabels(label -> {
                throw new AssertionError("Impact icons do not request a short label");
            }, 9, null, null);

            var mark = impactAt(frame, view, end);
            assertNull(frame.markAt(400, 312));
            assertTrue(Double.isNaN(mark.placementSeconds()));
            assertEquals(text("surface_time", "00:46").copy().append("\n")
                    .append(text("impact_coast", text("vessel", "61000001"))), mark.text());
            assertEquals(mark.text(), frame.detail(null, null, null, mark.key()));
        }
    }

    @Test
    public void distinguishesBothShipsEvenWhenTheirImpactIconsAreClose() {
        var own = forecast(VELOCITY, false, null);
        var target = forecast(new Vec3(-170, 0, 740), false, null);
        var end = endpoint(own.coast());
        var targetEnd = endpoint(target.coast());
        var view = view(end, 8_000_000);
        var frame = frame(view, data(own, target, List.of()));
        var targetIcon = view.project(targetEnd);

        assertTrue(view.project(end).distanceSquared(targetIcon.x(), targetIcon.y())
                < OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS);
        var ownMark = impactAt(frame, view, end);
        var targetMark = impactAt(frame, view, targetEnd);
        assertNotEquals(ownMark.key(), targetMark.key());
        assertEquals(text("impact_coast", text("target", "61000002")), targetMark.text().getSiblings().getLast());

        var cleared = frame(view, data(own, null, List.of()));
        assertEquals(ownMark.key(), cleared.markAt(targetIcon.x(), targetIcon.y()).key());
    }

    @Test
    public void distinguishesCoastingFromThePostBurnTrackForBothFlightModes() {
        var burn = new Burn(10, new OrbitVector(-20, 0, 0));
        for (boolean live : new boolean[]{false, true}) {
            var forecast = forecast(VELOCITY, live, burn);
            var end = endpoint(forecast.coast());
            var after = endpoint(forecast.nodes().getFirst().after());
            var view = view(end, 30_000);
            var frame = frame(view, data(forecast, null, List.of(burn)));

            var coastMark = impactAt(frame, view, end);
            var afterMark = impactAt(frame, view, after);
            assertEquals(MarkerTrack.COAST, coastMark.key().track());
            assertEquals(MarkerTrack.AFTER_BURN, afterMark.key().track());
            assertEquals(burn, afterMark.key().parent());
            assertEquals(text("surface_time", "00:45").copy().append("\n")
                    .append(text("impact_after_node", text("vessel", "61000001"), 1)), afterMark.text());
        }
    }

    @Test
    public void atmosphericImpactReplacesOnlyTheCoastMarkerEvenWithoutAFittedOrbit() {
        var sample = new LandingReport(new Vec3(100, 63, 100), 42.5, true, null, 300);
        var landing = OrbitalMapScene.LandingImpact.from(SYSTEM, OrbitalSystem.MOTHER_PLANET, 63, sample, 0, 310);
        assertEquals(42, landing.at(), 0);
        var view = view(landing.absolute(), 80_000);
        var coast = forecast(VELOCITY, true, null);
        for (boolean fitted : new boolean[]{true, false}) {
            var data = new Data(SHIP, null, fitted ? coast : null, null, null, List.of(), null,
                    null, false, Map.of(), null, null, null, landing, null);
            var frame = frame(view, data);
            var mark = impactAt(frame, view, landing.absolute());
            assertEquals(text("surface_time", "≈00:42").copy().append("\n")
                    .append(text("impact_coast", text("vessel", "61000001"))), mark.text());
            var old = view.project(endpoint(coast.coast()));
            assertNull(frame.markAt(old.x(), old.y()));
        }
    }

    private static OrbitalMapForecast<ResourceLocation> forecast(Vec3 velocity, boolean live, @Nullable Burn burn) {
        var body = SYSTEM.body(OrbitalSystem.MOTHER_PLANET);
        var state = new OrbitalState(new Vec3(body.radius() + 5_000, 0, 0), velocity);
        var orbit = new Orbit(body.id(), OrbitElements.fromState(body.gravitationalParameter(), state, 0));
        return OrbitalMapForecast.calculate(new OrbitalMapOrbits(SYSTEM, orbit), live, burn, OrbitVector.NORTH, 0);
    }

    private static OrbitVector endpoint(Track<ResourceLocation> track) {
        var impact = track.impact();
        assertNotNull(impact);
        var end = track.legs().getLast().points().getLast();
        assertEquals(end.seconds(), impact.seconds(), 0);
        assertEquals(end.position(), impact.position());
        return end.position();
    }

    private static Data data(OrbitalMapForecast<ResourceLocation> own, @Nullable OrbitalMapForecast<ResourceLocation> target,
                             List<Burn> burns) {
        return new Data(SHIP, target == null ? null : new Contact(null, TARGET), own, target, null,
                burns, null, null, false, Map.of(), null, null, null, null, null);
    }

    private static OrbitalMapViewport view(OrbitVector center, double distance) {
        return OrbitalMapViewport.lookingAt(800, 600, center, distance, 0, 0, List.of());
    }

    private static Frame frame(OrbitalMapViewport view, Data data) {
        var frame = new Frame(view, new PixelRect(0, 0, 800, 600), Rect.at(0, 0, 800, 600),
                1, 1, new Coordinates(SYSTEM, 0, null), new ShipNames.Labels(Map.of()));
        OrbitalMapScene.addImpactMarkers(frame, data, 0);
        return frame;
    }

    private static Mark impactAt(Frame frame, OrbitalMapViewport view, OrbitVector position) {
        var point = view.project(position);
        var mark = frame.markAt(point.x(), point.y());
        assertNotNull(mark);
        assertEquals("IMPACT", mark.key().kind());
        assertEquals(point, mark.point());
        return mark;
    }
}
