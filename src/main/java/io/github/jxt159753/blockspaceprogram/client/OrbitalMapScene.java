package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.bodyName;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.distance;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.duration;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.text;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.VIEW_SMOOTHING;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits.vector;

import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.assembly.LandingReport;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Placed;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Priority;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Request;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Globe;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.PixelRect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Stroke;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Pan;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Point;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Segment;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Sphere;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Leg;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Node;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSunlight;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.awt.geom.Rectangle2D;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import org.joml.Vector2ic;

/** Builds the frame once so drawing and mouse input use the same geometry. */
final class OrbitalMapScene implements AutoCloseable {
    static final int SHIP = 0xff68d9ec;
    static final int TARGET = 0xfff095c3;
    static final int NODE = 0xffffbf68;
    static final int EXPIRED = 0xff8c99a8;
    private static final double PICK_RADIUS_SQUARED = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS + 1e-8;
    private static final int MARKER_RADIUS = 2;
    private static final int MIN_WIDTH_FOR_APSIS_ALTITUDES = 220;
    private static final int SNAP_RING_RADIUS = 7;
    private static final int HIGHLIGHT = 0xfffff4cd;
    private static final int NODE_RADIUS = 4;
    private static final int NODE_RING = 2;
    private static final float NODE_HOVER_SCALE = 1.3f;
    private static final int SECONDARY = 0x777892ae;
    private static final int SATELLITE = 0xff587896;
    private static final int[] BODY_COLORS = {SHIP, 0xff6cebc7, 0xffb8a4ff, 0xfff4a17a};
    private static final int[] AXIS_COLORS = {0xff68e593, 0xffbf9cff, 0xff69dff7};

    private final OrbitalMapRenderer renderer = new OrbitalMapRenderer();
    private final OrbitalMapClock animationClock = new OrbitalMapClock();
    private final Map<UUID, ShipMarker> shipMarkers = new HashMap<>();
    private final Map<UUID, Background> background = new HashMap<>();
    private final List<Satellite> satellites = new ArrayList<>();
    private final Map<ResourceLocation, Integer> bodyColors = new HashMap<>();
    private double yaw = -1.54;
    private double pitch = 0.92;
    private double distance;
    private double desiredDistance;
    private double minDistance = 40;
    private double maxDistance = 1;
    private double extent;
    private boolean resetZoom = true;
    private boolean captureView;
    private boolean flybyView;
    private OrbitVector centerOffset = OrbitVector.ZERO;
    @Nullable private Pan pan;
    private boolean panReleased;
    @Nullable private Burn centeredBurn;
    @Nullable private MarkerKey centeredMarker;
    @Nullable private OrbitalSystem system;
    @Nullable private Contact focus;
    @Nullable private Frame frame;

    @Nullable
    Contact focus() {
        return focus;
    }

    void focus(@Nullable Contact contact) {
        focus = contact;
        centerOffset = OrbitVector.ZERO;
        pan = null;
        stopCentering();
        resetZoom = true;
    }

    @Nullable
    OrbitVector panAnchor(double x, double y) {
        return frame == null ? null : centerOffset.add(frame.view.offsetOnCenterPlane(frame.pixelX(x), frame.pixelY(y)));
    }

    void pan(@Nullable OrbitVector anchor, double x, double y) {
        if (frame != null && anchor != null) {
            pan = new Pan(anchor, frame.pixelX(x), frame.pixelY(y));
            panReleased = false;
            stopCentering();
        }
    }

    void releasePan() {
        // A drag and release can both arrive before the next frame renders.
        panReleased = true;
    }

    void centerOn(Burn burn) {
        centeredBurn = burn;
        centeredMarker = null;
    }

    void centerOn(MarkerKey marker) {
        centeredMarker = marker;
        centeredBurn = null;
    }

    void stopCentering() {
        centeredBurn = null;
        centeredMarker = null;
    }

    void targetChanged() {
        if (centeredMarker != null && (centeredMarker.target() || centeredMarker.kind().equals("closest"))) {
            stopCentering();
        }
    }

    void replaceBurn(Burn old, @Nullable Burn replacement) {
        if (old.equals(centeredBurn)) {
            centeredBurn = replacement;
        }
        if (centeredMarker != null && old.equals(centeredMarker.parent())) {
            centeredMarker = replacement == null ? null : new MarkerKey(centeredMarker.kind(), centeredMarker.leg(),
                    centeredMarker.body(), replacement, centeredMarker.target(), centeredMarker.track());
        }
    }

    void rotate(double x, double y) {
        yaw = Math.IEEEremainder(yaw - x * 0.012, 2 * Math.PI);
        pitch = Math.clamp(pitch + y * 0.012, -1.54, 1.54);
    }

    void zoom(double wheel) {
        desiredDistance = Math.clamp(desiredDistance * Math.exp(-wheel * 0.24), minDistance, maxDistance);
    }

    void resetShipMotion() {
        animationClock.reset();
        shipMarkers.clear();
    }

    private OrbitVector shipPosition(UUID id, OrbitalMapShip ship, OrbitalSystem system, double now,
                                     double frameSeconds, boolean normalSpeed) {
        var sample = ship.markerSample();
        if (sample == null) {
            shipMarkers.remove(id);
            return vector(ship.position(system, now));
        }
        if (!normalSpeed) {
            return sample.position(now);
        }
        var marker = shipMarkers.get(id);
        if (marker == null) {
            marker = new ShipMarker(ship.sample(), new OrbitalMapMarker(sample));
            shipMarkers.put(id, marker);
        } else if (!marker.sample().equals(ship.sample())) {
            shipMarkers.put(id, new ShipMarker(ship.sample(), marker.motion()));
            return marker.motion().retarget(sample, now, frameSeconds);
        }
        return marker.motion().position(now, frameSeconds);
    }

    private void updateSystem(OrbitalSystem next) {
        if (system == next) {
            return;
        }
        system = next;
        resetShipMotion();
        background.clear();
        bodyColors.clear();
        satellites.clear();
        extent = next.root().radius() * 2;
        var extents = new HashMap<ResourceLocation, Double>();
        for (var body : next.bodies()) {
            bodyColors.put(body.id(), BODY_COLORS[bodyColors.size() % BODY_COLORS.length]);
            if (body.orbit() != null) {
                var orbit = body.orbit();
                double apoapsis = orbit.elements().apoapsis() + extents.getOrDefault(orbit.center(), 0d);
                extents.put(body.id(), apoapsis);
                extent = Math.max(extent, apoapsis + body.radius());
                satellites.add(new Satellite(body.id(), orbit.center(),
                        OrbitalMapForecast.revolution(new OrbitalMapOrbits(next, orbit))));
            }
        }
    }

    @Nullable
    Component render(GuiGraphics gui, Font font, Rect bounds, double sx, double sy, int mouseX, int mouseY,
                     OrbitalSystem system, Map<UUID, OrbitalMapShip> ships, ShipNames.Labels names, Data data, double now) {
        int left = (int) Math.round(bounds.left() * sx);
        int top = (int) Math.round(bounds.top() * sy);
        var area = new PixelRect(left, top, (int) Math.round(bounds.right() * sx) - left,
                (int) Math.round(bounds.bottom() * sy) - top);
        if (area.width() <= 0 || area.height() <= 0) {
            frame = null;
            return null;
        }
        updateSystem(system);
        double frameSeconds = System.nanoTime() / 1e9;
        boolean normalSpeed = OrbitalTimeWarpHud.rate() == 1;
        double positionTime = animationClock.update(now, frameSeconds, normalSpeed);
        if (!normalSpeed) {
            shipMarkers.clear();
        }
        shipMarkers.keySet().retainAll(ships.keySet());
        var positions = new HashMap<UUID, OrbitVector>();
        ships.forEach((id, ship) -> positions.put(id, shipPosition(id, ship, system, positionTime, frameSeconds, normalSpeed)));
        background.keySet().retainAll(ships.keySet());

        var focusBody = focus == null || focus.body() == null ? null : system.findBody(focus.body());
        var focusShip = focus == null ? null : positions.get(focus.ship());
        var flyby = focusedApproach(focusBody == null ? null : focusBody.id(), data);
        var capture = focusBody != null && focusBody.orbit() != null ? capturedOrbit(focusBody.id(), data) : null;
        double focusTime = capture != null ? capture.from() : flyby == null ? positionTime : flyby.seconds();
        if (captureView != (capture != null) || flybyView != (flyby != null)) {
            captureView = capture != null;
            flybyView = flyby != null;
            resetZoom = true;
        }
        boolean bodyRelative = captureView || flybyView;
        var root = system.root();
        double halfAngle = Math.atan(OrbitalMapViewport.TAN_HALF_FOV * Math.min(1, area.width() / (double) area.height()));
        double overview = 1.08 * extent / Math.sin(halfAngle);
        minDistance = focusShip == null ? 1.06 * (focusBody == null ? root.radius() : focusBody.radius()) : 40;
        maxDistance = Math.max(8 * overview, focusShip == null ? 0 : 4 * focusShip.length());
        if (resetZoom) {
            desiredDistance = focusShip != null ? Math.max(1_000, system.body(ships.get(focus.ship()).center()).radius() / 8)
                    : focusBody == null ? overview : focusBody.radius() * Math.max(3.7, 1.12 / Math.sin(halfAngle));
            if (capture != null) {
                desiredDistance = Math.max(desiredDistance, 1.12 * capture.conic().apoapsis() / Math.sin(halfAngle));
            } else if (flyby != null) {
                desiredDistance = Math.max(desiredDistance, 1.12 * flyby.distance() / Math.sin(halfAngle));
            } else if (focusBody != null && data.selected() != null) {
                // Frame the whole local orbit on focus, leaving subsequent wheel zoom alone.
                var selected = ships.get(data.selected());
                var orbit = selected == null ? null : selected.orbit();
                if (orbit != null && orbit.center().equals(focusBody.id())
                        && orbit.elements().apoapsis() < system.sphereOfInfluence(orbit.center())) {
                    desiredDistance = Math.max(desiredDistance, 1.12 * orbit.elements().apoapsis() / Math.sin(halfAngle));
                }
            }
            distance = desiredDistance;
            resetZoom = false;
        }
        desiredDistance = Math.clamp(desiredDistance, minDistance, maxDistance);
        distance += (desiredDistance - distance) * VIEW_SMOOTHING;
        var focusPosition = focusShip != null ? focusShip : focusBody == null ? OrbitVector.ZERO
                : vector(system.bodyState(focusBody.id(), focusTime).position());

        var focusFrame = bodyRelative ? OrbitalMapTrackFrame.relativeTo(
                time -> vector(system.bodyState(focusBody.id(), time).position()), focusPosition) : null;
        var coordinates = new Coordinates(system, positionTime, focusFrame);
        if (pan == null) {
            var point = centeredPosition(data, coordinates, now);
            if (point == null) {
                stopCentering();
            }
            centerOffset = OrbitalMapViewport.moveOffset(centerOffset,
                    point == null ? null : point.subtract(focusPosition), maxDistance);
        }
        var center = pan == null ? focusPosition.add(centerOffset) : focusPosition;
        var bodies = List.copyOf(system.bodies());
        var spheres = bodies.stream().map(body -> {
            int radius = body.orbit() == null ? 9 : body.orbit().center().equals(root.id()) ? 6 : 4;
            return new Sphere(vector(system.bodyState(body.id(), focusTime).position()), body.radius(), radius * Math.max(sx, sy));
        }).toList();
        var view = OrbitalMapViewport.lookingAt(area.width(), area.height(), center, distance, yaw, pitch, spheres,
                pan, maxDistance);
        if (pan != null) {
            centerOffset = view.center().subtract(focusPosition);
            if (panReleased) {
                pan = null;
            }
        }
        var next = new Frame(view, area, bounds, sx, sy, coordinates, names);
        for (int i = 0; i < bodies.size(); i++) {
            var body = bodies.get(i);
            var sphere = view.spheres().get(i);
            var light = OrbitalSunlight.at(system, OrbitalMapOrbits.minecraftVector(sphere.center()), focusTime);
            next.globes.add(new Globe(body, sphere, PlanetFrame.primeMeridian(system, body, focusTime), light.direction()));
        }
        boolean fullSystem = !satellites.isEmpty();
        for (var satellite : satellites) {
            if (bodyRelative && satellite.body().equals(focusBody.id())) {
                fullSystem = false;
                continue;
            }
            var offset = vector(system.bodyState(satellite.parent(), focusTime).position());
            boolean targeted = data.target() != null && satellite.body().equals(data.target().body());
            boolean focused = focusBody != null && satellite.body().equals(focusBody.id());
            next.path(satellite.points(), (position, seconds) -> position.add(offset),
                    targeted ? 0xff966680 : focused ? 0x66587896 : SATELLITE, 1, null);
            fullSystem &= satellite.points().stream().allMatch(sample -> {
                var point = view.project(sample.position().add(offset));
                return point != null && view.contains(point);
            });
        }
        UUID targetShip = data.target() == null ? null : data.target().ship();
        if (!fullSystem) {
            for (var entry : ships.entrySet()) {
                var id = entry.getKey();
                var ship = entry.getValue();
                if (id.equals(data.selected()) || id.equals(targetShip) || ship.orbit() == null) {
                    continue;
                }
                var cached = background.get(id);
                if (cached == null || !cached.orbit().equals(ship.orbit()) || now < cached.seconds()
                        || now >= cached.seconds() + 1) {
                    var track = OrbitalMapForecast.background(new OrbitalMapOrbits(system, ship.orbit()), ship.isLive(), now);
                    cached = new Background(ship.orbit(), now, track);
                    background.put(id, cached);
                }
                drawTrack(next, cached.track(), SECONDARY, 1, null);
            }
        }
        if (data.dragPath() != null) {
            drawTrack(next, data.dragPath().track(), 0xff456079, 1, next.dragTracks);
        }
        if (data.current() != null) {
            var departure = data.current().departure();
            if (departure != data.current().coast()) {
                drawTrack(next, data.current().coast(), SECONDARY, 1, null);
            }
            drawTrack(next, departure, 0, 2, next.tracks);
            addOwnMarkers(next, data, departure, null, now);
            if (!bodyRelative) {
                addEncounters(next, system, data.current(), now);
            }
        }
        if (data.destination() != null) {
            drawTrack(next, data.destination().coast(), TARGET, 2, null);
            addMarkers(next, data.destination().coast(), null, true, MarkerTrack.COAST, now, false, null);
            if (data.destination().preview() != null) {
                drawTrack(next, data.destination().preview(), TARGET, 2, null);
                addMarkers(next, data.destination().preview(), null, true, MarkerTrack.AFTER_BURN, now, false, null);
            }
        }
        addManeuvers(next, data, now);
        addImpactMarkers(next, data, now);
        if (data.approach() != null) {
            var approach = data.approach();
            var label = text("closest_mark", distance(approach.distance()), duration(approach.seconds() - now));
            var own = approachPosition(coordinates, data, approach, false);
            var destination = approachPosition(coordinates, data, approach, true);
            next.mark(own, new MarkerKey("closest", 0, null, null, false, MarkerTrack.APPROACH),
                    label, null, TARGET, Priority.APPROACH, null);
            next.mark(destination, new MarkerKey("closest", 1, null, null, false, MarkerTrack.APPROACH),
                    label, null, TARGET, Priority.APPROACH, null);
            next.dash(own, destination);
        }
        positions.forEach((id, point) -> {
            if (!id.equals(data.selected()) && !id.equals(targetShip)) {
                next.ship(coordinates.positionAt(point, positionTime), id, false, false, font);
            }
        });
        var targetPosition = positions.get(targetShip);
        if (targetPosition != null) {
            next.ship(coordinates.positionAt(targetPosition, positionTime), targetShip, false, true, font);
        }
        var selectedPosition = positions.get(data.selected());
        if (selectedPosition != null) {
            next.ship(coordinates.positionAt(selectedPosition, positionTime), data.selected(), true, false, font);
        }
        var hoveredManeuver = next.maneuverAt(mouseX, mouseY);
        var hoveredShip = hoveredManeuver == null ? next.shipAt(mouseX, mouseY) : null;
        var hoveredBody = hoveredManeuver == null && hoveredShip == null ? next.bodyAt(mouseX, mouseY) : null;
        next.layoutLabels(font::width, font.lineHeight, hoveredBody, data.target() == null ? null : data.target().body());
        if (hoveredManeuver == null && hoveredShip == null) {
            hoveredShip = next.shipAt(mouseX, mouseY);
        }
        var hoveredMark = hoveredManeuver == null && hoveredShip == null ? next.markAt(mouseX, mouseY) : null;
        Mark snapped = null;
        if (data.snapAllowed() != null) {
            if (data.dragPath() != null) {
                snapped = next.dragMarkAt(mouseX, mouseY, data.snapAllowed());
            } else if (hoveredMark != null && data.snapAllowed().test(hoveredMark.placementSeconds())) {
                snapped = hoveredMark;
            }
        }
        if (snapped == null && hoveredMark == null && hoveredShip == null && hoveredBody != null) {
            next.drawSoi(hoveredBody, system.sphereOfInfluence(hoveredBody));
        }
        renderer.render(gui, area, view, next.globes, next.strokes, positionTime,
                ShipClientConfig.NIGHT_SIDE_BRIGHTNESS.get().floatValue());
        next.overlay(gui, font, snapped == null ? hoveredManeuver : null, snapped);
        if (next.contains(mouseX, mouseY)) {
            var detail = snapped == null ? next.detail(hoveredManeuver, hoveredShip, hoveredMark, data.selectedMarker())
                    : snapped.snap().marker().prompt().copy().append("\n").append(snapped.text());
            if (detail != null) {
                var lines = font.split(detail, Math.max(20, bounds.right() - bounds.left() - 12));
                gui.renderTooltip(font, lines, next::positionDetail, mouseX, mouseY);
            }
        }
        frame = next;
        return capture != null ? text("capture_view", bodyName(focusBody.id()))
                : flyby == null ? null : text("flyby_view", bodyName(focusBody.id()), duration(focusTime - now));
    }

    @Nullable
    private static Approach focusedApproach(@Nullable ResourceLocation body, Data data) {
        if (body == null || data.target() == null || !body.equals(data.target().body())
                || data.approach() == null || data.current() == null) {
            return null;
        }
        double time = data.approach().seconds();
        var track = data.current().preview() == null ? data.current().departure() : data.current().preview();
        return track.legs().stream().anyMatch(leg ->
                body.equals(leg.conic().center()) && time >= leg.from() && time <= leg.to()) ? data.approach() : null;
    }

    @Nullable
    private static Leg<ResourceLocation> capturedOrbit(ResourceLocation body, Data data) {
        if (data.plan() == null || data.current() == null || data.current().nodes().isEmpty()) {
            return null;
        }
        var after = data.current().nodes().getLast().after();
        if (after == null || after.legs().size() != 1) {
            return null;
        }
        var leg = after.legs().getFirst();
        return body.equals(leg.conic().center()) && Math.abs(leg.to() - leg.from() - leg.conic().period()) < 1e-6 ? leg : null;
    }

    @Nullable
    private OrbitVector centeredPosition(Data data, Coordinates coordinates, double now) {
        if (centeredBurn != null && data.burns().contains(centeredBurn)) {
            var node = predictedNode(data.current(), centeredBurn);
            return maneuverPosition(coordinates, data, centeredBurn, node, now);
        }
        var key = centeredMarker;
        if (key == null) {
            return null;
        }
        if (key.kind().equals("closest")) {
            var approach = data.approach();
            if (approach == null) {
                return null;
            }
            return approachPosition(coordinates, data, approach, key.leg() != 0);
        }
        if (key.track() == MarkerTrack.COAST && key.kind().equals(Kind.IMPACT.name())) {
            var landing = key.target() ? data.targetLanding() : data.landing();
            if (landing != null) return landing.position(coordinates);
        }
        var track = markerTrack(data, key);
        if (track != null) {
            for (var marker : track.markers()) {
                if (marker.leg() == key.leg() && marker.body().equals(key.body()) && marker.kind().name().equals(key.kind())) {
                    return coordinates.markerPosition(track, marker);
                }
            }
        }
        return null;
    }

    private static OrbitVector approachPosition(Coordinates coordinates, Data data, Approach approach, boolean target) {
        double seconds = approach.seconds();
        var position = target ? approach.targetPosition() : approach.shipPosition();
        var ownLeg = data.current() == null ? null : legAt(data.current().planned(), seconds);
        var leg = ownLeg;
        if (target && data.destination() != null) {
            var preview = data.destination().preview();
            leg = legAt(preview != null && seconds >= preview.from() ? preview : data.destination().coast(), seconds);
        } else if (target && ownLeg != null && (data.target() == null || !ownLeg.conic().center().equals(data.target().body()))) {
            leg = null;
        }
        return leg == null ? coordinates.positionAt(position, seconds)
                : coordinates.trackFrame(leg).positionAt(position, seconds);
    }

    @Nullable
    private static Leg<ResourceLocation> legAt(Track<ResourceLocation> track, double seconds) {
        return track.legs().stream().filter(leg -> seconds >= leg.from() && seconds <= leg.to()).findFirst().orElse(null);
    }

    @Nullable
    private static Track<ResourceLocation> markerTrack(Data data, MarkerKey key) {
        var forecast = key.target() ? data.destination() : data.current();
        if (forecast == null) {
            return null;
        }
        return switch (key.track()) {
            case DEPARTURE -> forecast.departure();
            case COAST -> forecast.coast();
            case AFTER_BURN -> {
                if (key.target()) {
                    yield forecast.preview();
                }
                var node = predictedNode(forecast, key.parent());
                yield node == null ? null : node.after();
            }
            case APPROACH -> null;
        };
    }

    private void drawTrack(Frame frame, Track<ResourceLocation> track, int color, float width,
                           @Nullable List<TimedStroke> pickable) {
        // Planned departures use amber. Subsequent legs use the color of the attracting body.
        boolean departure = true;
        for (var leg : track.legs()) {
            int ink = color == 0 || color == NODE && !departure ? bodyColors.get(leg.conic().center()) : color;
            frame.path(leg.points(), frame.coordinates.trackFrame(leg), ink, width, pickable);
            departure = false;
        }
    }

    private void addEncounters(Frame frame, OrbitalSystem system, OrbitalMapForecast<ResourceLocation> forecast, double now) {
        var entries = new HashMap<ResourceLocation, Double>();
        firstEntries(forecast.departure(), entries);
        if (forecast.preview() != null) {
            firstEntries(forecast.preview(), entries);
        }
        entries.forEach((id, seconds) -> {
            var body = system.body(id);
            var center = vector(system.bodyState(id, seconds).position());
            var label = text("encounter_outline", bodyName(id), duration(seconds - now));
            frame.encounter(center, body.radius(), system.sphereOfInfluence(id), bodyColors.get(id), label);
        });
    }

    private static void firstEntries(Track<ResourceLocation> track, Map<ResourceLocation, Double> entries) {
        for (var marker : track.markers()) {
            if (marker.kind() == Kind.ENTRY) {
                entries.merge(marker.body(), marker.seconds(), Math::min);
            }
        }
    }

    private void addManeuvers(Frame frame, Data data, double now) {
        for (int index = 0; index < data.burns().size(); index++) {
            var burn = data.burns().get(index);
            var node = predictedNode(data.current(), burn);
            boolean expired = expired(data, burn, now);
            boolean selected = burn.equals(data.selectedBurn());
            var position = maneuverPosition(frame.coordinates, data, burn, node, now);
            if (node != null && node.after() != null) {
                drawTrack(frame, node.after(), NODE, 2, data.plan() == null ? null : frame.tracks);
                addOwnMarkers(frame, data, node.after(), burn, now);
            }
            if (position != null) {
                var marker = expired ? null : data.nodeMarkers().get(burn);
                var time = duration(burn.seconds() - now);
                var label = expired ? text("expired") : marker == null ? text("node_numbered_marker", index + 1, time)
                        : text("node_numbered_at_marker", index + 1, marker.label(), time);
                frame.maneuver(position, burn, index + 1, label, marker, expired ? EXPIRED : NODE, selected);
                if (selected && !expired && !data.armed() && node != null) {
                    frame.handles(node, position);
                }
            }
        }
    }

    @Nullable
    static Node<ResourceLocation> predictedNode(@Nullable OrbitalMapForecast<ResourceLocation> forecast, Burn burn) {
        return forecast == null ? null : forecast.nodes().stream().filter(node -> node.burn().equals(burn)).findFirst().orElse(null);
    }

    private static boolean expired(Data data, Burn burn, double now) {
        return !data.armed() && burn.seconds() < now || data.plan() != null && data.plan().completed(burn);
    }

    @Nullable
    private static OrbitVector maneuverPosition(Coordinates coordinates, Data data, Burn burn,
                                                @Nullable Node<ResourceLocation> node, double now) {
        if (expired(data, burn, now) && data.plan() != null) {
            var position = data.plan().lastPosition(burn);
            return position == null ? null : coordinates.trackFrame(position.center(), position.centerFrom())
                    .positionAt(position.absolute(), burn.seconds());
        }
        return node == null ? null : coordinates.trackFrame(node.center(), node.centerFrom())
                .positionAt(node.position(), burn.seconds());
    }

    private static void addOwnMarkers(Frame frame, Data data, Track<ResourceLocation> track, @Nullable Burn parent,
                                      double now) {
        var drag = data.dragPath();
        boolean moving = drag != null && Objects.equals(drag.parent(), parent);
        var snap = moving ? SnapMode.DRAG : parent == null || data.plan() != null ? SnapMode.PLACE : null;
        // On small maps the full values are still available in the tooltip and node panel.
        boolean heights = parent != null && parent.equals(data.selectedBurn())
                && frame.bounds.right() - frame.bounds.left() >= MIN_WIDTH_FOR_APSIS_ALTITUDES;
        addMarkers(frame, moving ? drag.track() : track, parent, false,
                parent == null ? MarkerTrack.DEPARTURE : MarkerTrack.AFTER_BURN, now, heights, snap);
    }

    private static void addMarkers(Frame frame, Track<ResourceLocation> track, @Nullable Burn parent,
                                   boolean target, MarkerTrack source, double now, boolean heights, @Nullable SnapMode mode) {
        for (var marker : track.markers()) {
            if (marker.kind() != Kind.IMPACT) {
                var key = new MarkerKey(marker.kind().name(), marker.leg(), marker.body(), parent, target, source);
                addTrackMarker(frame, track, marker, key, now, heights, mode, null);
            }
        }
    }

    static void addImpactMarkers(Frame frame, Data data, double now) {
        var current = data.current();
        if (data.landing() != null) {
            addLandingImpact(frame, data.landing(), data.selected(), false, now);
        } else if (current != null) {
            addImpact(frame, current.coast(), data.selected(), false, null, 0, now);
        }
        if (current != null) {
            for (var node : current.nodes()) {
                int number = data.burns().indexOf(node.burn()) + 1;
                if (number > 0) {
                    addImpact(frame, node.after(), data.selected(), false, node.burn(), number, now);
                }
            }
        }
        var destination = data.destination();
        if (data.targetLanding() != null) {
            addLandingImpact(frame, data.targetLanding(), data.target().ship(), true, now);
        } else if (destination != null) {
            addImpact(frame, destination.coast(), data.target().ship(), true, null, 0, now);
        }
        if (destination != null) {
            addImpact(frame, destination.preview(), data.target().ship(), true, null, 1, now);
        }
    }

    private static void addLandingImpact(Frame frame, LandingImpact landing, UUID ship, boolean target, double now) {
        var vessel = text(target ? "target" : "vessel", frame.names.get(ship).text());
        var key = new MarkerKey(Kind.IMPACT.name(), 0, landing.body(), null, target, MarkerTrack.COAST);
        var label = landing.time(now).copy().append("\n").append(text("impact_coast", vessel));
        frame.mark(landing.position(frame.coordinates), key, label, null, target ? TARGET : 0xffff877e, Priority.IMPACT, null);
    }

    private static void addImpact(Frame frame, @Nullable Track<ResourceLocation> track, UUID ship,
                                  boolean target, @Nullable Burn parent, int number, double now) {
        var marker = track == null ? null : track.impact();
        if (marker != null) {
            var vessel = text(target ? "target" : "vessel", frame.names.get(ship).text());
            var source = number == 0 ? text("impact_coast", vessel) : text("impact_after_node", vessel, number);
            var key = new MarkerKey(Kind.IMPACT.name(), marker.leg(), marker.body(), parent, target,
                    number == 0 ? MarkerTrack.COAST : MarkerTrack.AFTER_BURN);
            addTrackMarker(frame, track, marker, key, now, false, null, source);
        }
    }

    private static void addTrackMarker(Frame frame, Track<ResourceLocation> track,
                                       OrbitalMapForecast.Marker<ResourceLocation> marker, MarkerKey key, double now,
                                       boolean heights, @Nullable SnapMode mode, @Nullable Component impactSource) {
        String time = duration(marker.seconds() - now);
        Priority priority = switch (marker.kind()) {
            case ENTRY, EXIT -> Priority.SOI;
            case IMPACT -> Priority.IMPACT;
            default -> Priority.APSIS;
        };
        Component label = switch (marker.kind()) {
            case PERIAPSIS -> text("periapsis_marker", distance(marker.altitude()), time);
            case APOAPSIS -> text("apoapsis_marker", distance(marker.altitude()), time);
            case ASCENDING -> text("ascending_node", time);
            case DESCENDING -> text("descending_node", time);
            case ENTRY -> text("soi_entry", bodyName(marker.body()), time);
            case EXIT -> text("soi_exit", bodyName(marker.body()), time);
            case IMPACT -> text("surface_time", time).copy().append("\n").append(impactSource);
        };
        int ink = key.target() ? TARGET : markerColor(marker.kind());
        var shortLabel = markerLabel(marker.kind());
        if (heights && (marker.kind() == Kind.PERIAPSIS || marker.kind() == Kind.APOAPSIS)) {
            shortLabel = shortLabel.copy().append(" " + distance(marker.altitude()));
        }
        var location = mode == null ? null : OrbitalMapNodeMarker.of(marker.kind());
        var snap = location == null ? null : new Snap(location, marker.seconds(), mode);
        frame.mark(frame.coordinates.markerPosition(track, marker), key, label, shortLabel, ink, priority, snap);
    }

    static int markerColor(Kind kind) {
        return switch (kind) {
            case PERIAPSIS, DESCENDING -> SHIP;
            case IMPACT -> 0xffff877e;
            case ENTRY, EXIT -> 0xff6cebc7;
            default -> NODE;
        };
    }

    @Nullable
    static Component markerLabel(Kind kind) {
        String shortKey = switch (kind) {
            case PERIAPSIS -> "marker_short.pe";
            case APOAPSIS -> "marker_short.ap";
            case ASCENDING -> "marker_short.an";
            case DESCENDING -> "marker_short.dn";
            case ENTRY, EXIT -> "marker_short.soi";
            case IMPACT -> null;
        };
        return shortKey == null ? null : text(shortKey);
    }

    @Nullable
    Contact contactAt(double x, double y) {
        if (frame == null) {
            return null;
        }
        UUID ship = frame.shipAt(x, y);
        ResourceLocation body = ship == null ? frame.bodyAt(x, y) : null;
        return ship != null ? new Contact(null, ship) : body == null ? null : new Contact(body, null);
    }

    @Nullable
    MarkerHit markerAt(double x, double y) {
        var hit = frame == null ? null : frame.markAt(x, y);
        return hit == null ? null : new MarkerHit(hit.key(), hit.placementSeconds());
    }

    double snapDragAt(double x, double y, DoublePredicate allowed) {
        var mark = frame == null ? null : frame.dragMarkAt(x, y, allowed);
        return mark == null ? Double.NaN : mark.snap().seconds();
    }

    @Nullable
    ManeuverHit maneuverAt(double x, double y) {
        return frame == null ? null : frame.maneuverAt(x, y);
    }

    double orbitAt(double x, double y, double earliest, double latest, boolean movingNode) {
        return frame == null ? Double.NaN : frame.orbitAt(x, y, earliest, latest, movingNode ? frame.dragTracks : frame.tracks);
    }

    @Override
    public void close() {
        renderer.close();
    }

    record Contact(@Nullable ResourceLocation body, @Nullable UUID ship) {
        Component label(ShipNames.Labels names) {
            return body != null ? bodyName(body) : text("vessel", names.get(ship).text());
        }
    }

    record Data(@Nullable UUID selected, @Nullable Contact target, @Nullable OrbitalMapForecast<ResourceLocation> current,
                @Nullable OrbitalMapForecast<ResourceLocation> destination, @Nullable Approach approach,
                List<Burn> burns, @Nullable Burn selectedBurn, @Nullable ManeuverPlan plan, boolean armed,
                Map<Burn, OrbitalMapNodeMarker> nodeMarkers, @Nullable OrbitalMapDrag<ResourceLocation> dragPath,
                @Nullable MarkerKey selectedMarker, @Nullable DoublePredicate snapAllowed,
                @Nullable LandingImpact landing, @Nullable LandingImpact targetLanding) {}

    record LandingImpact(ResourceLocation body, OrbitVector absolute, double at, boolean estimated) {
        static LandingImpact from(OrbitalSystem system, ResourceLocation body, double seaLevel, LandingReport report,
                double now, long gameTime) {
            double at = now + report.remaining(gameTime);
            var relative = PlanetFrame.atDimension(system, system.body(body), seaLevel, report.impact(), at).relativePosition();
            var absolute = system.bodyState(body, at).position().add(relative);
            return new LandingImpact(body, vector(absolute), at, report.estimated());
        }

        OrbitVector position(Coordinates coordinates) {
            return coordinates.trackFrame(body, coordinates.now()).positionAt(absolute, at);
        }

        Component time(double now) {
            return text("surface_time", (estimated ? "≈" : "") + duration(at - now));
        }
    }

    enum MarkerTrack { DEPARTURE, COAST, AFTER_BURN, APPROACH }
    record MarkerKey(String kind, int leg, @Nullable ResourceLocation body, @Nullable Burn parent,
                     boolean target, MarkerTrack track) {}
    record MarkerHit(MarkerKey key, double placementSeconds) {}

    static int axisColor(int axis) {
        return AXIS_COLORS[axis];
    }

    record ManeuverHit(Burn burn, @Nullable Handle handle) {}
    record Handle(int index, double dx, double dy) {
        int axis() {
            return index / 2;
        }

        double motion(double x, double y) {
            return (index % 2 == 0 ? 1 : -1) * (dx * x + dy * y);
        }
    }

    private record ShipMarker(FlightTrajectory sample, OrbitalMapMarker motion) {}

    private record Satellite(ResourceLocation body, ResourceLocation parent, List<OrbitalMapForecast.Point> points) {}
    private record Background(Orbit orbit, double seconds, Track<ResourceLocation> track) {}
    private record TimedStroke(Segment segment, double from, double to) {}
    private enum SnapMode { PLACE, DRAG }
    private record Snap(OrbitalMapNodeMarker marker, double seconds, SnapMode mode) {}
    record Mark(Point point, MarkerKey key, Component text, @Nullable Component shortText, int color,
                Priority priority, @Nullable Snap snap) {
        double placementSeconds() {
            return snap == null || snap.mode() != SnapMode.PLACE ? Double.NaN : snap.seconds();
        }
    }
    private record NodeIcon(Point point, Burn burn, int number, Component text, @Nullable OrbitalMapNodeMarker marker,
                            int color, boolean selected) {
        int outerRadius() {
            return NODE_RADIUS + (selected ? NODE_RING : 0);
        }

        boolean hovered(@Nullable ManeuverHit hit) {
            return hit != null && hit.handle() == null && burn.equals(hit.burn());
        }
    }
    private record HandleIcon(Point point, ManeuverHit hit, int color) {}
    private record ShipIcon(Point point, UUID id, int color, @Nullable OrbitalMapIcon icon, Component label) {
        int radius() {
            return icon == null ? 1 : 4;
        }
    }
    private record EncounterLabel(Rect anchor, Component text, int color) {}
    record Coordinates(OrbitalSystem system, double now, @Nullable OrbitalMapTrackFrame focus) {
        OrbitVector positionAt(OrbitVector position, double seconds) {
            return focus == null ? position : focus.positionAt(position, seconds);
        }

        OrbitalMapTrackFrame trackFrame(Leg<ResourceLocation> leg) {
            return trackFrame(leg.conic().center(), leg.centerFrom());
        }

        OrbitalMapTrackFrame trackFrame(ResourceLocation center, double from) {
            return focus != null ? focus : OrbitalMapTrackFrame.anchored(system.body(center).orbit() == null, from, now,
                    time -> vector(system.bodyState(center, time).position()));
        }

        OrbitVector markerPosition(Track<ResourceLocation> track, OrbitalMapForecast.Marker<ResourceLocation> marker) {
            var frame = track.legs().isEmpty() ? trackFrame(marker.body(), track.from())
                    : trackFrame(track.legs().get(marker.leg()));
            return frame.positionAt(marker.position(), marker.seconds());
        }
    }

    static final class Frame {
        private final OrbitalMapViewport view;
        private final PixelRect area;
        private final Rect bounds;
        private final double sx;
        private final double sy;
        private final Coordinates coordinates;
        private final List<Globe> globes = new ArrayList<>();
        private final List<Stroke> strokes = new ArrayList<>();
        private final List<TimedStroke> tracks = new ArrayList<>();
        private final List<TimedStroke> dragTracks = new ArrayList<>();
        private final List<Mark> marks = new ArrayList<>();
        private final List<EncounterLabel> encounters = new ArrayList<>();
        private final List<ShipIcon> ships = new ArrayList<>();
        private final List<NodeIcon> nodes = new ArrayList<>();
        private final List<HandleIcon> handles = new ArrayList<>();
        private final Map<Rect, Mark> markerLabels = new HashMap<>();
        private final Map<Rect, UUID> shipLabels = new HashMap<>();
        private final Map<Request, Rect> bodyAnchors = new IdentityHashMap<>();
        private final ShipNames.Labels names;
        @Nullable private Rect targetDisc;
        @Nullable private Rect scaleBounds;
        private List<Placed> labels = List.of();

        Frame(OrbitalMapViewport view, PixelRect area, Rect bounds, double sx, double sy, Coordinates coordinates,
                ShipNames.Labels names) {
            this.view = view;
            this.area = area;
            this.bounds = bounds;
            this.sx = sx;
            this.sy = sy;
            this.coordinates = coordinates;
            this.names = names;
        }

        void path(List<OrbitalMapForecast.Point> samples, OrbitalMapTrackFrame trackFrame, int color, float width,
                  @Nullable List<TimedStroke> pickable) {
            OrbitVector previous = null;
            for (int i = 0; i < samples.size(); i++) {
                var sample = samples.get(i);
                var point = trackFrame.positionAt(sample.position(), sample.seconds());
                if (previous != null) {
                    var segment = line(previous, point, color, width);
                    if (pickable != null && segment != null) {
                        pickable.add(new TimedStroke(segment, samples.get(i - 1).seconds(), sample.seconds()));
                    }
                }
                previous = point;
            }
        }

        @Nullable
        Segment line(OrbitVector a, OrbitVector b, int color, float width) {
            var segment = view.project(a, b);
            if (segment != null) {
                strokes.add(new Stroke(segment, color, width));
            }
            return segment;
        }

        void drawSoi(ResourceLocation id, double radius) {
            if (!Double.isFinite(radius)) {
                return;
            }
            var center = globes.stream().filter(globe -> globe.id().equals(id)).findFirst().orElseThrow().sphere().center();
            for (int axis = 0; axis < 3; axis++) {
                OrbitVector previous = center.add(new OrbitVector(axis == 0 ? 0 : radius, axis == 0 ? radius : 0, 0));
                for (int step = 1; step <= 64; step++) {
                    double a = Math.cos(step * Math.PI / 32) * radius;
                    double b = Math.sin(step * Math.PI / 32) * radius;
                    var point = center.add(new OrbitVector(axis == 0 ? 0 : a, axis == 1 ? 0 : axis == 0 ? a : b,
                            axis == 2 ? 0 : b));
                    line(previous, point, 0xff53758f, 1);
                    previous = point;
                }
            }
        }

        void encounter(OrbitVector center, double radius, double soi, int color, Component label) {
            var point = view.project(center);
            if (point == null) {
                return;
            }
            circle(center, soi, color & 0x55ffffff);
            circle(center, radius, color & 0x99ffffff);
            if (view.contains(point)) {
                double pixels = radius * view.focal() / point.z();
                var anchor = new Rect(guiX(point.x() - pixels), guiY(point.y() - pixels),
                        guiX(point.x() + pixels), guiY(point.y() + pixels));
                encounters.add(new EncounterLabel(anchor, label, color));
            }
        }

        private void circle(OrbitVector center, double radius, int color) {
            var right = view.right().scale(radius);
            var up = view.up().scale(radius);
            var previous = center.add(right);
            for (int step = 1; step <= 64; step++) {
                double angle = step * Math.PI / 32;
                var point = center.add(right.scale(Math.cos(angle))).add(up.scale(Math.sin(angle)));
                line(previous, point, color, 1);
                previous = point;
            }
        }

        void dash(OrbitVector a, OrbitVector b) {
            var segment = view.project(a, b);
            if (segment == null) {
                return;
            }
            double length = Math.hypot(segment.a().x() - segment.b().x(), segment.a().y() - segment.b().y());
            int count = Math.clamp((int) (length / 10), 1, 64);
            for (int i = 0; i < count; i++) {
                var start = segment.at(i / (double) count);
                var end = segment.at((i + 0.55) / count);
                strokes.add(new Stroke(new Segment(start, end, 0, 1), TARGET, 1));
            }
        }

        void mark(OrbitVector position, MarkerKey key, Component text, @Nullable Component shortText, int color,
                  Priority priority, @Nullable Snap snap) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                boolean hidden = view.hidden(point);
                marks.add(new Mark(point, key, text, shortText, hidden ? color & 0x99ffffff : color, priority,
                        hidden ? null : snap));
            }
        }

        void ship(OrbitVector position, UUID id, boolean selected, boolean target, Font font) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                int color = selected ? SHIP : target ? TARGET : 0xcc8eabc6;
                var label = Component.literal(ShipNameText.fit(names.get(id), font, Math.min(144, (bounds.right() - bounds.left()) / 2)));
                var icon = selected ? OrbitalMapIcon.SHIP : target ? OrbitalMapIcon.TARGET : null;
                ships.add(new ShipIcon(point, id, view.hidden(point) ? color & 0x99ffffff : color, icon, label));
            }
        }

        void maneuver(OrbitVector position, Burn burn, int number, Component label, @Nullable OrbitalMapNodeMarker marker,
                      int color, boolean selected) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                nodes.add(new NodeIcon(point, burn, number, label, marker, view.hidden(point) ? color & 0x99ffffff : color,
                        selected));
            }
        }

        void handles(OrbitalMapForecast.Node<?> node, OrbitVector origin) {
            var pivot = view.project(origin);
            if (pivot == null || !view.contains(pivot)) {
                return;
            }
            var axes = List.of(node.frame().prograde(), node.frame().normal(), node.frame().radialOut());
            double extent = 74 * pivot.z() / view.focal();
            for (int index = 0; index < axes.size() * 2; index++) {
                int color = axisColor(index / 2);
                var position = origin.add(axes.get(index / 2).scale(index % 2 == 0 ? extent : -extent));
                var end = view.project(position);
                line(origin, position, color, 2.5f);
                if (end != null && view.contains(end)) {
                    double dx = (end.x() - pivot.x()) / sx;
                    double dy = (end.y() - pivot.y()) / sy;
                    double length = Math.hypot(dx, dy);
                    if (length > 0) {
                        var handle = new Handle(index, dx / length, dy / length);
                        handles.add(new HandleIcon(end, new ManeuverHit(node.burn(), handle),
                                view.hidden(end) ? color & 0x99ffffff : color));
                    }
                }
            }
        }

        private double pixelX(double guiX) {
            return guiX * sx - area.left();
        }

        private double pixelY(double guiY) {
            return guiY * sy - area.top();
        }

        private int guiX(double x) {
            return (int) Math.round((x + area.left()) / sx);
        }

        private int guiY(double y) {
            return (int) Math.round((y + area.top()) / sy);
        }

        private boolean contains(double x, double y) {
            return x >= bounds.left() && x < bounds.right() && y >= bounds.top() && y < bounds.bottom();
        }

        @Nullable
        ResourceLocation bodyAt(double x, double y) {
            int index = contains(x, y) ? view.pickSphere(pixelX(x), pixelY(y)) : -1;
            return index < 0 ? null : globes.get(index).id();
        }

        @Nullable
        UUID shipAt(double x, double y) {
            if (!contains(x, y)) {
                return null;
            }
            for (var label : shipLabels.entrySet()) {
                if (label.getKey().contains(x, y)) {
                    return label.getValue();
                }
            }
            UUID result = null;
            double nearest = Double.POSITIVE_INFINITY;
            double depth = Double.POSITIVE_INFINITY;
            for (var ship : ships) {
                double error = ship.point().distanceSquared(pixelX(x), pixelY(y));
                if ((error <= PICK_RADIUS_SQUARED || iconBounds(ship.point(), ship.radius()).contains(x, y))
                        && (error < nearest || error == nearest && ship.point().z() < depth)) {
                    result = ship.id();
                    nearest = error;
                    depth = ship.point().z();
                }
            }
            return result;
        }

        @Nullable
        Mark markAt(double x, double y) {
            return markAt(x, y, mark -> true);
        }

        @Nullable
        Mark dragMarkAt(double x, double y, DoublePredicate allowed) {
            return markAt(x, y, mark -> mark.snap() != null && mark.snap().mode() == SnapMode.DRAG
                    && allowed.test(mark.snap().seconds()));
        }

        @Nullable
        private Mark markAt(double x, double y, Predicate<Mark> matches) {
            if (!contains(x, y)) {
                return null;
            }
            for (var entry : markerLabels.entrySet()) {
                var rect = entry.getKey();
                if (x >= rect.left() && x < rect.right() && y >= rect.top() && y < rect.bottom()
                        && matches.test(entry.getValue())) {
                    return entry.getValue();
                }
            }
            Mark result = null;
            double radius = Math.max(OrbitalMapViewport.PICK_RADIUS, (MARKER_RADIUS + 1) * Math.min(sx, sy));
            double nearest = radius * radius;
            for (var mark : marks) {
                double error = mark.point().distanceSquared(pixelX(x), pixelY(y));
                if ((error < nearest || error == nearest && result != null && mark.priority().compareTo(result.priority()) < 0)
                        && matches.test(mark)) {
                    result = mark;
                    nearest = error;
                }
            }
            return result;
        }

        @Nullable
        ManeuverHit maneuverAt(double x, double y) {
            if (!contains(x, y)) {
                return null;
            }
            double px = pixelX(x);
            double py = pixelY(y);
            double nearest = Double.POSITIVE_INFINITY;
            ManeuverHit result = null;
            for (var node : nodes) {
                double radius = (node.outerRadius() + 0.5) * NODE_HOVER_SCALE;
                double hit = Math.abs(px - node.point().x()) / sx + Math.abs(py - node.point().y()) / sy;
                double error = node.point().distanceSquared(px, py);
                if (hit <= radius && error < nearest) {
                    nearest = error;
                    result = new ManeuverHit(node.burn(), null);
                }
            }
            for (var handle : handles) {
                double error = handle.point().distanceSquared(px, py);
                if (error < Math.min(nearest, PICK_RADIUS_SQUARED)) {
                    nearest = error;
                    result = handle.hit();
                }
            }
            return result;
        }

        double orbitAt(double x, double y, double earliest, double latest, List<TimedStroke> candidates) {
            if (!contains(x, y)) {
                return Double.NaN;
            }
            double px = pixelX(x);
            double py = pixelY(y);
            double nearest = PICK_RADIUS_SQUARED;
            double time = Double.NaN;
            for (var track : candidates) {
                var segment = track.segment();
                double fraction = segment.fraction(px, py);
                var point = segment.at(fraction);
                double error = point.distanceSquared(px, py);
                double seconds = track.from() + (track.to() - track.from()) * segment.worldFraction(fraction);
                if (error <= nearest && seconds >= earliest && seconds <= latest && view.contains(point) && !view.hidden(point)) {
                    nearest = error;
                    time = seconds;
                }
            }
            return time;
        }

        void layoutLabels(ToIntFunction<Component> textWidth, int lineHeight, @Nullable ResourceLocation hoveredBody,
                          @Nullable ResourceLocation targetBody) {
            var blockers = new ArrayList<Rect>();
            var discs = new ArrayList<Rect>();
            var requests = new ArrayList<Request>();
            var shortMarks = new IdentityHashMap<Request, Mark>();
            var namedShips = new IdentityHashMap<Request, UUID>();
            for (var globe : globes) {
                var clip = view.sphereBounds(globe.sphere());
                if (clip == null) {
                    continue;
                }
                var rect = new Rect(guiX((1 + clip.left()) * view.width() / 2),
                        guiY((1 - clip.top()) * view.height() / 2), guiX((1 + clip.right()) * view.width() / 2),
                        guiY((1 - clip.bottom()) * view.height() / 2));
                boolean targeted = globe.id().equals(targetBody);
                if (targeted && bounds.contains(rect.inflate(3))) {
                    targetDisc = rect.inflate(3);
                    rect = targetDisc;
                }
                discs.add(rect);
                int color = targeted ? TARGET : globe.id().equals(hoveredBody) ? SHIP : 0xffe6f0ff;
                var request = request(textWidth, lineHeight, bodyName(globe.id()), Priority.BODY, color, rect);
                requests.add(request);
                bodyAnchors.put(request, rect);
            }
            for (var encounter : encounters) {
                requests.add(request(textWidth, lineHeight, encounter.text(), Priority.BODY, encounter.color(), encounter.anchor()));
            }
            for (var mark : marks) {
                var anchor = iconBounds(mark.point(), MARKER_RADIUS);
                blockers.add(anchor);
                if (mark.shortText() != null) {
                    var request = request(textWidth, lineHeight, mark.shortText(), mark.priority(), mark.color() | 0xff000000, anchor);
                    requests.add(request);
                    shortMarks.put(request, mark);
                }
            }
            for (var ship : ships) {
                var anchor = iconBounds(ship.point(), ship.radius());
                blockers.add(anchor);
                var request = request(textWidth, lineHeight, ship.label(), Priority.SHIP, ship.color() | 0xff000000, anchor);
                requests.add(request);
                namedShips.put(request, ship.id());
            }
            for (var handle : handles) {
                blockers.add(iconBounds(handle.point(), 2));
            }
            for (var node : nodes) {
                // Reserve the enlarged footprint so a marker's label stays put during hover.
                var anchor = iconBounds(node.point(), (int) Math.ceil((node.outerRadius() + 0.5) * NODE_HOVER_SCALE));
                blockers.add(anchor);
                if (node.marker() != null) {
                    requests.add(request(textWidth, lineHeight, node.marker().label(), Priority.NODE,
                            node.color() | 0xff000000, anchor));
                }
            }
            labels = OrbitalMapLabels.place(bounds, requests, blockers,
                    rect -> discs.stream().anyMatch(rect::overlaps) || crossesOrbit(rect));
            // Leave the corner free for ship, maneuver and orbit markers when they pass through it.
            int scaleWidth = Math.min(88, (bounds.right() - bounds.left()) / 3);
            var corner = Rect.at(bounds.left() + 6, bounds.bottom() - 27, scaleWidth, 21);
            if (scaleWidth >= 52 && bounds.contains(corner) && blockers.stream().noneMatch(corner::overlaps)
                    && labels.stream().noneMatch(label -> corner.overlaps(label.bounds().inflate(2)))) {
                scaleBounds = corner;
            }
            for (var label : labels) {
                var mark = shortMarks.get(label.request());
                if (mark != null) {
                    markerLabels.put(label.bounds(), mark);
                }
                UUID ship = namedShips.get(label.request());
                if (ship != null) {
                    shipLabels.put(label.bounds(), ship);
                }
            }
        }

        private Rect iconBounds(Point point, int radius) {
            return Rect.at(guiX(point.x()) - radius, guiY(point.y()) - radius, 2 * radius + 1, 2 * radius + 1);
        }

        @Nullable
        Component detail(@Nullable ManeuverHit maneuver, @Nullable UUID ship, @Nullable Mark mark,
                         @Nullable MarkerKey selectedMarker) {
            if (maneuver != null) {
                if (maneuver.handle() != null) {
                    return text("handle_" + maneuver.handle().index());
                }
                return nodes.stream().filter(node -> node.burn().equals(maneuver.burn()))
                        .map(NodeIcon::text).findFirst().orElse(null);
            }
            if (ship != null) {
                return ShipNameText.tooltip(ship, text("vessel", names.get(ship).text()));
            }
            if (mark != null) {
                return mark.text();
            }
            return selectedMarker == null ? null : marks.stream().filter(candidate -> candidate.key().equals(selectedMarker))
                    .map(Mark::text).findFirst().orElse(null);
        }

        private Vector2ic positionDetail(int screenWidth, int screenHeight, int mouseX, int mouseY, int width, int height) {
            int padding = 5;
            var pointer = Rect.at(mouseX, mouseY, 1, 1);
            for (var box : OrbitalMapLabels.around(pointer, width + 2 * padding, height + 2 * padding)) {
                if (bounds.contains(box) && labels.stream().noneMatch(label -> box.overlaps(label.bounds().inflate(1)))) {
                    return new Vector2i(box.left() + padding, box.top() + padding);
                }
            }
            return DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, mouseX, mouseY, width, height);
        }

        void overlay(GuiGraphics gui, Font font, @Nullable ManeuverHit hoveredManeuver, @Nullable Mark snapped) {
            gui.enableScissor(bounds.left(), bounds.top(), bounds.right(), bounds.bottom());
            if (scaleBounds != null) drawScale(gui, font, scaleBounds);
            for (var label : labels) {
                var disc = bodyAnchors.get(label.request());
                if (disc == null || disc.inflate(9).overlaps(label.bounds())) continue;
                var box = label.bounds();
                int x = Math.clamp((disc.left() + disc.right()) / 2, box.left(), box.right());
                int y = Math.clamp((disc.top() + disc.bottom()) / 2, box.top(), box.bottom());
                FlightAttitudeMarkers.line(gui.bufferSource().getBuffer(RenderType.gui()), gui.pose().last().pose(),
                        Math.clamp(x, disc.left(), disc.right()), Math.clamp(y, disc.top(), disc.bottom()),
                        x, y, label.color() & 0x88ffffff);
            }
            if (targetDisc != null) {
                for (int x : new int[]{targetDisc.left(), targetDisc.right()}) {
                    for (int y : new int[]{targetDisc.top(), targetDisc.bottom()}) {
                        gui.hLine(x, x + (x == targetDisc.left() ? 3 : -3), y, TARGET);
                        gui.vLine(x, y, y + (y == targetDisc.top() ? 4 : -4), TARGET);
                    }
                }
            }
            for (var mark : marks) {
                drawMarker(gui, mark.key().kind(), mark.color(), guiX(mark.point().x()), guiY(mark.point().y()),
                        mark == snapped ? MARKER_RADIUS + 1 : MARKER_RADIUS);
            }
            for (var ship : ships) {
                var anchor = iconBounds(ship.point(), ship.radius());
                if (ship.icon() != null) {
                    ship.icon().draw(gui, anchor.left(), anchor.top() + 1, 0xff050b14);
                    ship.icon().draw(gui, anchor.left(), anchor.top(), ship.color());
                } else {
                    gui.fill(anchor.left(), anchor.top(), anchor.right(), anchor.bottom(), 0xff0b1523);
                    gui.fill(anchor.left() + 1, anchor.top() + 1, anchor.right() - 1, anchor.bottom() - 1, ship.color());
                }
            }
            for (var handle : handles) {
                diamond(gui, guiX(handle.point().x()), guiY(handle.point().y()), 2, handle.color());
            }
            for (var node : nodes) {
                if (!node.selected()) {
                    drawManeuver(gui, font, node, node.hovered(hoveredManeuver));
                }
            }
            for (var node : nodes) {
                if (node.selected()) {
                    drawManeuver(gui, font, node, node.hovered(hoveredManeuver));
                }
            }
            if (snapped != null) {
                drawSnapRing(gui, guiX(snapped.point().x()), guiY(snapped.point().y()));
            }
            for (var label : labels) {
                var box = label.bounds();
                gui.fill(box.left() - 2, box.top() - 1, box.right() + 2, box.bottom() + 1, 0xb006111f);
                gui.drawString(font, label.text(), box.left(), box.top(), label.color(), false);
            }
            gui.disableScissor();
        }

        private void drawScale(GuiGraphics gui, Font font, Rect box) {
            var scale = view.scaleBar(box.right() - box.left() - 8, sx);
            double meters = scale.meters();
            String label = meters >= 1000 ? Math.round(meters / 1000) + " km"
                    : BigDecimal.valueOf(meters).stripTrailingZeros().toPlainString() + " m";
            int left = box.left() + 4;
            int right = left + scale.width();
            int y = box.bottom() - 4;
            int ink = 0xffb6d7e8;
            int edge = left + Math.max(font.width(label), scale.width()) + 4;
            if (edge > box.right()) return;
            gui.fill(box.left(), box.top(), edge, box.bottom(), 0xa006111f);
            gui.drawString(font, label, left, box.top() + 3, ink, false);
            gui.hLine(left, right, y, ink);
            gui.vLine(left, y - 5, y, ink);
            gui.vLine((left + right) / 2, y - 3, y, ink);
            gui.vLine(right, y - 5, y, ink);
        }

        private void drawManeuver(GuiGraphics gui, Font font, NodeIcon node, boolean hovered) {
            gui.pose().pushPose();
            gui.pose().translate(guiX(node.point().x()) + 0.5, guiY(node.point().y()) + 0.5, 0);
            if (hovered) {
                gui.pose().scale(NODE_HOVER_SCALE, NODE_HOVER_SCALE, 1);
            }
            gui.pose().translate(-0.5, -0.5, 0);
            if (node.selected()) {
                diamond(gui, 0, 0, node.outerRadius(), HIGHLIGHT);
            }
            diamond(gui, 0, 0, NODE_RADIUS, node.color());

            String number = Integer.toString(node.number());
            gui.pose().translate(0.5, 0.5, 1);
            gui.pose().scale(0.68f, 0.68f, 1);
            gui.drawString(font, number, -font.width(number) / 2, -font.lineHeight / 2, 0xff0b1523, false);
            gui.pose().popPose();
        }

        private static Request request(ToIntFunction<Component> textWidth, int lineHeight,
                                       Component text, Priority priority, int color, Rect anchor) {
            return new Request(text, priority, color, OrbitalMapLabels.around(anchor, textWidth.applyAsInt(text), lineHeight));
        }

        private static void drawSnapRing(GuiGraphics gui, int x, int y) {
            for (int step = 0; step < 48; step++) {
                double angle = step * Math.PI / 24;
                int px = x + (int) Math.round(SNAP_RING_RADIUS * Math.cos(angle));
                int py = y + (int) Math.round(SNAP_RING_RADIUS * Math.sin(angle));
                gui.fill(px, py, px + 1, py + 1, HIGHLIGHT);
            }
        }

        static void drawMarker(GuiGraphics gui, String kind, int color, int x, int y, int r) {
            switch (kind) {
                case "ASCENDING", "DESCENDING" -> {
                    int sign = kind.equals("ASCENDING") ? 1 : -1;
                    for (int row = 0; row <= r; row++) {
                        gui.hLine(x - row, x + row, y + (row - r / 2) * sign, color);
                    }
                }
                case "APOAPSIS" -> {
                    gui.hLine(x - r + 1, x + r - 1, y - r, color);
                    gui.hLine(x - r + 1, x + r - 1, y + r, color);
                    gui.vLine(x - r, y - r, y + r, color);
                    gui.vLine(x + r, y - r, y + r, color);
                }
                case "IMPACT" -> {
                    for (int row = -r; row <= r; row++) {
                        gui.fill(x + row, y + row, x + row + 1, y + row + 1, color);
                        gui.fill(x - row, y + row, x - row + 1, y + row + 1, color);
                    }
                }
                case "ENTRY", "EXIT", "closest" -> gui.renderOutline(x - r, y - r, 2 * r + 1, 2 * r + 1, color);
                default -> diamond(gui, x, y, r, color);
            }
        }

        private static void diamond(GuiGraphics gui, int x, int y, int radius, int color) {
            for (int row = -radius; row <= radius; row++) {
                int extent = radius - Math.abs(row);
                gui.hLine(x - extent, x + extent, y + row, color);
            }
        }

        private boolean crossesOrbit(Rect rect) {
            var pixels = new Rectangle2D.Double(pixelX(rect.left()), pixelY(rect.top()),
                    (rect.right() - rect.left()) * sx, (rect.bottom() - rect.top()) * sy);
            for (var stroke : strokes) {
                var line = stroke.segment();
                if (pixels.intersectsLine(line.a().x(), line.a().y(), line.b().x(), line.b().y())) {
                    return true;
                }
            }
            return false;
        }
    }
}
