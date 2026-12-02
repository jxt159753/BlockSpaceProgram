package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.bodyName;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.distance;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.duration;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.shortId;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.text;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.VIEW_SMOOTHING;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits.vector;

import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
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
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Leg;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Node;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Builds the frame once so drawing and mouse input use the same geometry. */
final class OrbitalMapScene implements AutoCloseable {
    static final int SHIP = 0xff68d9ec;
    static final int TARGET = 0xfff095c3;
    static final int NODE = 0xffffbf68;
    static final int EXPIRED = 0xff8c99a8;
    private static final double PICK_RADIUS_SQUARED = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS + 1e-8;
    private static final int SECONDARY = 0x777892ae;
    private static final int SATELLITE = 0xff48627a;
    private static final int[] BODY_COLORS = {SHIP, 0xff6cebc7, 0xffb8a4ff, 0xfff4a17a};
    private static final int[] AXIS_COLORS = {0xff68e593, 0xffbf9cff, 0xff69dff7};

    private final OrbitalMapRenderer renderer = new OrbitalMapRenderer();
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
    private OrbitVector centerOffset = OrbitVector.ZERO;
    @Nullable private Pan pan;
    private boolean panReleased;
    @Nullable private Burn centeredBurn;
    @Nullable private MarkerKey centeredMarker;
    @Nullable private OrbitalSystem system;
    @Nullable private Contact focus;
    @Nullable private Frame frame;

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
                    centeredMarker.body(), replacement, centeredMarker.target(), centeredMarker.preview());
        }
    }

    void rotate(double x, double y) {
        yaw = Math.IEEEremainder(yaw - x * 0.012, 2 * Math.PI);
        pitch = Math.clamp(pitch + y * 0.012, -1.54, 1.54);
    }

    void zoom(double wheel) {
        desiredDistance = Math.clamp(desiredDistance * Math.exp(-wheel * 0.24), minDistance, maxDistance);
    }

    private void updateSystem(OrbitalSystem next) {
        if (system == next) {
            return;
        }
        system = next;
        background.clear();
        bodyColors.clear();
        satellites.clear();
        extent = next.body(OrbitalSystem.MOTHER_PLANET).radius() * 2;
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

    void render(GuiGraphics gui, Font font, Rect bounds, double sx, double sy, int mouseX, int mouseY,
                OrbitalSystem system, Map<UUID, OrbitalMapShip> ships, Data data, double now) {
        int left = (int) Math.round(bounds.left() * sx);
        int top = (int) Math.round(bounds.top() * sy);
        var area = new PixelRect(left, top, (int) Math.round(bounds.right() * sx) - left,
                (int) Math.round(bounds.bottom() * sy) - top);
        if (area.width() <= 0 || area.height() <= 0) {
            frame = null;
            return;
        }
        updateSystem(system);
        var positions = new HashMap<UUID, OrbitVector>();
        ships.forEach((id, ship) -> positions.put(id, vector(ship.position(system, now))));
        background.keySet().retainAll(ships.keySet());

        var focusBody = focus == null || focus.body() == null ? null : system.findBody(focus.body());
        var focusShip = focus == null ? null : positions.get(focus.ship());
        var flyby = focusedApproach(focusBody == null ? null : focusBody.id(), data);
        var capture = focusBody != null && focusBody.orbit() != null ? capturedOrbit(focusBody.id(), data) : null;
        double focusTime = capture != null ? capture.from() : flyby == null ? now : flyby.seconds();
        if (captureView != (capture != null)) {
            captureView = capture != null;
            resetZoom = true;
        }
        var root = system.body(OrbitalSystem.MOTHER_PLANET);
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
            }
            distance = desiredDistance;
            resetZoom = false;
        }
        desiredDistance = Math.clamp(desiredDistance, minDistance, maxDistance);
        distance += (desiredDistance - distance) * VIEW_SMOOTHING;
        var focusPosition = focusShip != null ? focusShip : focusBody == null ? OrbitVector.ZERO
                : vector(system.bodyState(focusBody.id(), focusTime).position());

        var bodyFrame = capture == null ? null : new BodyFrame(system, focusBody.id(), focusPosition);
        if (pan == null) {
            var point = centeredPosition(data, bodyFrame, now);
            if (point == null) {
                stopCentering();
            }
            centerOffset = OrbitalMapViewport.moveOffset(centerOffset,
                    point == null ? null : point.subtract(focusPosition), maxDistance);
        }
        var center = pan == null ? focusPosition.add(centerOffset) : focusPosition;
        var bodies = List.copyOf(system.bodies());
        var spheres = bodies.stream().map(body -> new Sphere(
                vector(system.bodyState(body.id(), body == focusBody || captureView ? focusTime : now).position()),
                body.radius())).toList();
        var view = OrbitalMapViewport.lookingAt(area.width(), area.height(), center, distance, yaw, pitch, spheres,
                4 * Math.max(sx, sy), pan, maxDistance);
        if (pan != null) {
            centerOffset = view.center().subtract(focusPosition);
            if (panReleased) {
                pan = null;
            }
        }
        var next = new Frame(view, area, bounds, sx, sy, bodyFrame);
        for (int i = 0; i < bodies.size(); i++) {
            var body = bodies.get(i);
            next.globes.add(new Globe(body.id(), view.spheres().get(i),
                    PlanetFrame.primeMeridian(system, body, body == focusBody || captureView ? focusTime : now)));
        }
        boolean fullSystem = !satellites.isEmpty();
        for (var satellite : satellites) {
            if (captureView && satellite.body().equals(focusBody.id())) {
                fullSystem = false;
                continue;
            }
            var offset = vector(system.bodyState(satellite.parent(), now).position());
            boolean targeted = data.target() != null && satellite.body().equals(data.target().body());
                next.path(satellite.points(), offset, targeted ? 0xff966680 : SATELLITE, 1, null);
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
            drawTrack(next, data.dragPath(), 0xff456079, 1, next.dragTracks);
        }
        if (data.current() != null) {
            var departure = data.current().departure();
            if (departure != data.current().coast()) {
                drawTrack(next, data.current().coast(), SECONDARY, 1, null);
            }
            drawTrack(next, departure, 0, 2, next.tracks);
            addMarkers(next, departure, null, false, false, false, now);
        }
        if (data.destination() != null) {
            drawTrack(next, data.destination().coast(), TARGET, 2, null);
            addMarkers(next, data.destination().coast(), null, true, false, false, now);
            if (data.destination().preview() != null) {
                drawTrack(next, data.destination().preview(), TARGET, 2, null);
                addMarkers(next, data.destination().preview(), null, true, true, false, now);
            }
        }
        addManeuvers(next, data, now);
        if (data.approach() != null) {
            var approach = data.approach();
            var label = text("closest_mark", distance(approach.distance()), duration(approach.seconds() - now));
            var own = next.positionAt(approach.shipPosition(), approach.seconds());
            var destination = next.positionAt(approach.targetPosition(), approach.seconds());
            next.mark(own, new MarkerKey("closest", 0, null, null, false, false),
                    label, TARGET, Priority.APPROACH, data.selectedBurn() != null && data.current().preview() != null);
            next.mark(destination, new MarkerKey("closest", 1, null, null, false, false),
                    label, TARGET, Priority.APPROACH, false);
            next.dash(own, destination);
        }
        positions.forEach((id, point) -> {
            if (!id.equals(data.selected()) && !id.equals(targetShip)) {
                next.ship(next.positionAt(point, now), id, false, false);
            }
        });
        var targetPosition = positions.get(targetShip);
        if (targetPosition != null) {
            next.ship(next.positionAt(targetPosition, now), targetShip, false, true);
        }
        var selectedPosition = positions.get(data.selected());
        if (selectedPosition != null) {
            next.ship(next.positionAt(selectedPosition, now), data.selected(), true, false);
        }
        var hoveredManeuver = next.maneuverAt(mouseX, mouseY);
        var hoveredShip = hoveredManeuver == null ? next.shipAt(mouseX, mouseY) : null;
        var hoveredMarker = hoveredManeuver == null && hoveredShip == null ? next.markerAt(mouseX, mouseY) : null;
        var hoveredBody = hoveredManeuver == null && hoveredShip == null && hoveredMarker == null ? next.bodyAt(mouseX, mouseY) : null;
        if (hoveredBody != null) {
            next.drawSoi(hoveredBody, system.sphereOfInfluence(hoveredBody));
        }
        renderer.render(gui, area, view, next.globes, next.strokes, now,
                ShipClientConfig.NIGHT_SIDE_BRIGHTNESS.get().floatValue());
        var flybyLabel = capture != null ? text("capture_view", bodyName(focusBody.id()))
                : flyby == null ? null : text("flyby_view", bodyName(focusBody.id()), duration(focusTime - now));
        next.overlay(gui, font, hoveredBody, hoveredShip, hoveredMarker, data.selectedMarker(), hoveredManeuver, flybyLabel);
        frame = next;
    }

    @Nullable
    private static Approach focusedApproach(@Nullable ResourceLocation body, Data data) {
        if (body == null || data.target() == null || !body.equals(data.target().body())
                || data.approach() == null || data.current() == null || data.current().preview() == null) {
            return null;
        }
        double time = data.approach().seconds();
        return data.current().preview().legs().stream().anyMatch(leg ->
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
    private OrbitVector centeredPosition(Data data, @Nullable BodyFrame bodyFrame, double now) {
        if (centeredBurn != null && data.burns().contains(centeredBurn)) {
            var node = predictedNode(data.current(), centeredBurn);
            var position = maneuverPosition(data, centeredBurn, node, now);
            return position == null ? null : BodyFrame.positionAt(bodyFrame, position, centeredBurn.seconds());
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
            var position = key.leg() == 0 ? approach.shipPosition() : approach.targetPosition();
            return BodyFrame.positionAt(bodyFrame, position, approach.seconds());
        }
        var track = markerTrack(data, key);
        if (track != null) {
            for (var marker : track.markers()) {
                if (marker.leg() == key.leg() && marker.body().equals(key.body()) && marker.kind().name().equals(key.kind())) {
                    return BodyFrame.positionAt(bodyFrame, marker.position(), marker.seconds());
                }
            }
        }
        return null;
    }

    @Nullable
    private static Track<ResourceLocation> markerTrack(Data data, MarkerKey key) {
        if (key.target()) {
            var destination = data.destination();
            return destination == null ? null : key.preview() ? destination.preview() : destination.coast();
        }
        if (key.parent() != null) {
            var node = predictedNode(data.current(), key.parent());
            return node == null ? null : node.after();
        }
        return data.current() == null ? null : data.current().departure();
    }

    private void drawTrack(Frame frame, Track<ResourceLocation> track, int color, float width,
                           @Nullable List<TimedStroke> pickable) {
        // Planned departures use amber. Subsequent legs use the color of the attracting body.
        boolean departure = true;
        for (var leg : track.legs()) {
            int ink = color == 0 || color == NODE && !departure ? bodyColors.get(leg.conic().center()) : color;
            frame.path(leg.points(), null, ink, width, pickable);
            departure = false;
        }
    }

    private void addManeuvers(Frame frame, Data data, double now) {
        for (var burn : data.burns()) {
            var node = predictedNode(data.current(), burn);
            boolean expired = expired(data, burn, now);
            boolean selected = burn.equals(data.selectedBurn());
            var position = maneuverPosition(data, burn, node, now);
            if (node != null && node.after() != null) {
                drawTrack(frame, node.after(), NODE, 2, data.plan() == null ? null : frame.tracks);
                addMarkers(frame, node.after(), burn, false, false, selected, now);
            }
            if (position != null) {
                position = frame.positionAt(position, burn.seconds());
                var label = expired ? text("expired") : text("node_marker", duration(burn.seconds() - now));
                frame.maneuver(position, burn, label, expired ? EXPIRED : NODE, selected);
                if (selected && !expired && !data.armed() && node != null) {
                    frame.handles(node, position);
                }
            }
        }
    }

    @Nullable
    private static Node<ResourceLocation> predictedNode(@Nullable OrbitalMapForecast<ResourceLocation> forecast, Burn burn) {
        return forecast == null ? null : forecast.nodes().stream().filter(node -> node.burn().equals(burn)).findFirst().orElse(null);
    }

    private static boolean expired(Data data, Burn burn, double now) {
        return !data.armed() && burn.seconds() < now;
    }

    @Nullable
    private static OrbitVector maneuverPosition(Data data, Burn burn, @Nullable Node<ResourceLocation> node, double now) {
        if (expired(data, burn, now) && data.plan() != null) {
            return data.plan().lastPosition(burn);
        }
        return node == null ? null : node.position();
    }

    private static void addMarkers(Frame frame, Track<ResourceLocation> track, @Nullable Burn parent,
                                   boolean target, boolean preview, boolean show, double now) {
        for (var marker : track.markers()) {
            String time = duration(marker.seconds() - now);
            var key = new MarkerKey(marker.kind().name(), marker.leg(), marker.body(), parent, target, preview);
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
                case IMPACT -> text("surface_time", time);
            };
            int ink = target ? TARGET : switch (marker.kind()) {
                case PERIAPSIS, DESCENDING -> SHIP;
                case IMPACT -> 0xffff877e;
                case ENTRY, EXIT -> 0xff6cebc7;
                default -> NODE;
            };
            frame.mark(frame.positionAt(marker.position(), marker.seconds()), key, label, ink, priority, show);
        }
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
    MarkerKey markerAt(double x, double y) {
        return frame == null ? null : frame.markerAt(x, y);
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
        Component label() {
            return body != null ? bodyName(body) : text("vessel", shortId(ship));
        }
    }

    record Data(@Nullable UUID selected, @Nullable Contact target, @Nullable OrbitalMapForecast<ResourceLocation> current,
                @Nullable OrbitalMapForecast<ResourceLocation> destination, @Nullable Approach approach,
                List<Burn> burns, @Nullable Burn selectedBurn, @Nullable ManeuverPlan plan, boolean armed,
                @Nullable Track<ResourceLocation> dragPath, @Nullable MarkerKey selectedMarker) {}

    record MarkerKey(String kind, int leg, @Nullable ResourceLocation body, @Nullable Burn parent,
                     boolean target, boolean preview) {}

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

    private record Satellite(ResourceLocation body, ResourceLocation parent, List<OrbitalMapForecast.Point> points) {}
    private record Background(Orbit orbit, double seconds, Track<ResourceLocation> track) {}
    private record TimedStroke(Segment segment, double from, double to) {}
    private record Mark(Point point, MarkerKey key, Component text, int color, Priority priority, boolean show) {}
    private record NodeIcon(Point point, Burn burn, Component text, int color, boolean selected) {}
    private record HandleIcon(Point point, ManeuverHit hit, int color) {}
    private record ShipIcon(Point point, UUID id, int color, int radius) {}
    private record BodyFrame(OrbitalSystem system, ResourceLocation body, OrbitVector origin) {
        static OrbitVector positionAt(@Nullable BodyFrame frame, OrbitVector position, double seconds) {
            return frame == null ? position : position
                    .subtract(vector(frame.system().bodyState(frame.body(), seconds).position())).add(frame.origin());
        }
    }

    private static final class Frame {
        private final OrbitalMapViewport view;
        private final PixelRect area;
        private final Rect bounds;
        private final double sx;
        private final double sy;
        @Nullable private final BodyFrame bodyFrame;
        private final List<Globe> globes = new ArrayList<>();
        private final List<Stroke> strokes = new ArrayList<>();
        private final List<TimedStroke> tracks = new ArrayList<>();
        private final List<TimedStroke> dragTracks = new ArrayList<>();
        private final List<Mark> marks = new ArrayList<>();
        private final List<ShipIcon> ships = new ArrayList<>();
        private final List<NodeIcon> nodes = new ArrayList<>();
        private final List<HandleIcon> handles = new ArrayList<>();

        Frame(OrbitalMapViewport view, PixelRect area, Rect bounds, double sx, double sy, @Nullable BodyFrame bodyFrame) {
            this.view = view;
            this.area = area;
            this.bounds = bounds;
            this.sx = sx;
            this.sy = sy;
            this.bodyFrame = bodyFrame;
        }

        OrbitVector positionAt(OrbitVector position, double seconds) {
            return BodyFrame.positionAt(bodyFrame, position, seconds);
        }

        void path(List<OrbitalMapForecast.Point> samples, @Nullable OrbitVector staticOffset, int color, float width,
                  @Nullable List<TimedStroke> pickable) {
            OrbitVector previous = null;
            for (int i = 0; i < samples.size(); i++) {
                var sample = samples.get(i);
                var point = staticOffset == null ? positionAt(sample.position(), sample.seconds()) : sample.position().add(staticOffset);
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

        void mark(OrbitVector position, MarkerKey key, Component text, int color, Priority priority, boolean show) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                marks.add(new Mark(point, key, text, view.hidden(point) ? color & 0x99ffffff : color, priority, show));
            }
        }

        void ship(OrbitVector position, UUID id, boolean selected, boolean target) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                int color = selected ? SHIP : target ? TARGET : 0xcc8eabc6;
                ships.add(new ShipIcon(point, id, view.hidden(point) ? color & 0x99ffffff : color, selected || target ? 2 : 1));
            }
        }

        void maneuver(OrbitVector position, Burn burn, Component label, int color, boolean selected) {
            var point = view.project(position);
            if (point != null && view.contains(point)) {
                nodes.add(new NodeIcon(point, burn, label, view.hidden(point) ? color & 0x99ffffff : color, selected));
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
            UUID result = null;
            double nearest = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS;
            double depth = Double.POSITIVE_INFINITY;
            for (var ship : ships) {
                double error = ship.point().distanceSquared(pixelX(x), pixelY(y));
                if (error < nearest || error == nearest && ship.point().z() < depth) {
                    result = ship.id();
                    nearest = error;
                    depth = ship.point().z();
                }
            }
            return contains(x, y) ? result : null;
        }

        @Nullable
        MarkerKey markerAt(double x, double y) {
            Mark result = null;
            double nearest = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS;
            for (var mark : marks) {
                double error = mark.point().distanceSquared(pixelX(x), pixelY(y));
                if (error < nearest || error == nearest && result != null
                        && mark.priority().compareTo(result.priority()) < 0) {
                    result = mark;
                    nearest = error;
                }
            }
            return !contains(x, y) || result == null ? null : result.key();
        }

        @Nullable
        ManeuverHit maneuverAt(double x, double y) {
            if (!contains(x, y)) {
                return null;
            }
            double px = pixelX(x);
            double py = pixelY(y);
            double nearest = PICK_RADIUS_SQUARED;
            ManeuverHit result = null;
            for (var node : nodes) {
                double error = node.point().distanceSquared(px, py);
                if (error <= nearest) {
                    nearest = error;
                    result = new ManeuverHit(node.burn(), null);
                }
            }
            for (var handle : handles) {
                double error = handle.point().distanceSquared(px, py);
                if (error < nearest) {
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

        void overlay(GuiGraphics gui, Font font, @Nullable ResourceLocation hoveredBody, @Nullable UUID hoveredShip,
                     @Nullable MarkerKey hoveredMarker, @Nullable MarkerKey selectedMarker,
                     @Nullable ManeuverHit hoveredManeuver, @Nullable Component flybyLabel) {
            var blockers = new ArrayList<Rect>();
            var discs = new ArrayList<Rect>();
            var requests = new ArrayList<Request>();
            gui.enableScissor(bounds.left(), bounds.top(), bounds.right(), bounds.bottom());
            if (flybyLabel != null) {
                var position = Rect.at(bounds.left() + 6, bounds.bottom() - 13, font.width(flybyLabel), font.lineHeight);
                blockers.add(position);
                gui.drawString(font, flybyLabel, position.left(), position.top(), TARGET);
            }
            for (var globe : globes) {
                var clip = view.sphereBounds(globe.sphere());
                if (clip == null) {
                    continue;
                }
                var rect = new Rect(guiX((1 + clip.left()) * view.width() / 2),
                        guiY((1 - clip.top()) * view.height() / 2), guiX((1 + clip.right()) * view.width() / 2),
                        guiY((1 - clip.bottom()) * view.height() / 2));
                discs.add(rect);
                request(font, requests, bodyName(globe.id()), Priority.BODY,
                        globe.id().equals(hoveredBody) ? SHIP : 0xffe6f0ff, rect);
            }
            for (var mark : marks) {
                int x = guiX(mark.point().x());
                int y = guiY(mark.point().y());
                int radius = 2;
                var anchor = Rect.at(x - radius, y - radius, 2 * radius + 1, 2 * radius + 1);
                drawMarker(gui, mark, x, y, radius);
                blockers.add(anchor);
                if (mark.show() || mark.key().equals(hoveredMarker) || mark.key().equals(selectedMarker)) {
                    request(font, requests, mark.text(), mark.priority(), mark.color() | 0xff000000, anchor);
                }
            }
            for (var ship : ships) {
                int x = guiX(ship.point().x());
                int y = guiY(ship.point().y());
                int radius = ship.radius();
                var anchor = Rect.at(x - radius, y - radius, 2 * radius + 1, 2 * radius + 1);
                gui.fill(anchor.left(), anchor.top(), anchor.right(), anchor.bottom(), 0xff0b1523);
                gui.fill(x - radius + 1, y - radius + 1, x + radius, y + radius, ship.color());
                blockers.add(anchor);
                if (ship.id().equals(hoveredShip)) {
                    request(font, requests, text("vessel", shortId(ship.id())), Priority.SHIP, ship.color() | 0xff000000, anchor);
                }
            }
            for (var handle : handles) {
                int x = guiX(handle.point().x());
                int y = guiY(handle.point().y());
                var anchor = Rect.at(x - 2, y - 2, 5, 5);
                diamond(gui, x, y, 2, handle.color());
                blockers.add(anchor);
                if (handle.hit().equals(hoveredManeuver)) {
                    request(font, requests, text("handle_" + handle.hit().handle().index()), Priority.NODE,
                            handle.color() | 0xff000000, anchor);
                }
            }
            for (var node : nodes) {
                int x = guiX(node.point().x());
                int y = guiY(node.point().y());
                int radius = node.selected() ? 3 : 2;
                var anchor = Rect.at(x - radius, y - radius, 2 * radius + 1, 2 * radius + 1);
                diamond(gui, x, y, radius, node.color());
                blockers.add(anchor);
                if (node.selected() || hoveredManeuver != null && node.burn().equals(hoveredManeuver.burn())
                        && hoveredManeuver.handle() == null) {
                    request(font, requests, node.text(), Priority.NODE, node.color() | 0xff000000, anchor);
                }
            }
            for (var label : OrbitalMapLabels.place(bounds, requests, blockers,
                    rect -> discs.stream().anyMatch(rect::overlaps) || crossesOrbit(rect))) {
                gui.drawString(font, label.text(), label.bounds().left(), label.bounds().top(), label.color());
            }
            gui.disableScissor();
        }

        private static void request(Font font, List<Request> requests, Component text, Priority priority, int color, Rect anchor) {
            requests.add(new Request(text, priority, color, OrbitalMapLabels.around(anchor, font.width(text), font.lineHeight)));
        }

        private static void drawMarker(GuiGraphics gui, Mark mark, int x, int y, int radius) {
            switch (mark.key().kind()) {
                case "ASCENDING", "DESCENDING" -> {
                    int sign = mark.key().kind().equals("ASCENDING") ? 1 : -1;
                    for (int row = 0; row <= radius; row++) {
                        gui.hLine(x - row, x + row, y + (row - 1) * sign, mark.color());
                    }
                }
                case "IMPACT" -> {
                    gui.hLine(x - radius, x + radius, y, mark.color());
                    gui.vLine(x, y - radius - 1, y + radius + 1, mark.color());
                }
                case "ENTRY", "EXIT", "closest" ->
                        gui.renderOutline(x - radius, y - radius, 2 * radius + 1, 2 * radius + 1, mark.color());
                default -> diamond(gui, x, y, radius, mark.color());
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
