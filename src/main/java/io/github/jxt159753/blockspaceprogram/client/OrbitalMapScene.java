package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.bodyName;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.distance;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.duration;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.shortId;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScreen.text;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits.vector;

import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Priority;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Request;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Globe;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.PixelRect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Stroke;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Point;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Segment;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Sphere;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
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
    private static final int SECONDARY = 0x777892ae;
    private static final int SATELLITE = 0xff48627a;
    private static final int[] BODY_COLORS = {SHIP, 0xff6cebc7, 0xffb8a4ff, 0xfff4a17a};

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
    @Nullable private OrbitalSystem system;
    @Nullable private Contact focus;
    @Nullable private Frame frame;

    void focus(@Nullable Contact contact) {
        focus = contact;
        resetZoom = true;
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
        double focusTime = flyby == null ? now : flyby.seconds();
        var root = system.body(OrbitalSystem.MOTHER_PLANET);
        double halfAngle = Math.atan(OrbitalMapViewport.TAN_HALF_FOV * Math.min(1, area.width() / (double) area.height()));
        double overview = 1.08 * extent / Math.sin(halfAngle);
        minDistance = focusShip == null ? 1.06 * (focusBody == null ? root.radius() : focusBody.radius()) : 40;
        maxDistance = Math.max(8 * overview, focusShip == null ? 0 : 4 * focusShip.length());
        if (resetZoom) {
            desiredDistance = focusShip != null ? Math.max(1_000, system.body(ships.get(focus.ship()).center()).radius() / 8)
                    : focusBody == null ? overview : focusBody.radius() * Math.max(3.7, 1.12 / Math.sin(halfAngle));
            if (flyby != null) {
                desiredDistance = Math.max(desiredDistance, 1.12 * flyby.distance() / Math.sin(halfAngle));
            }
            distance = desiredDistance;
            resetZoom = false;
        }
        desiredDistance = Math.clamp(desiredDistance, minDistance, maxDistance);
        distance += (desiredDistance - distance) * 0.24;
        var center = focusShip != null ? focusShip : focusBody == null ? OrbitVector.ZERO
                : vector(system.bodyState(focusBody.id(), focusTime).position());

        var bodies = List.copyOf(system.bodies());
        var spheres = bodies.stream().map(body -> new Sphere(
                vector(system.bodyState(body.id(), body == focusBody ? focusTime : now).position()), body.radius())).toList();
        var view = OrbitalMapViewport.lookingAt(area.width(), area.height(), center, distance, yaw, pitch, spheres,
                4 * Math.max(sx, sy));
        var next = new Frame(view, area, bounds, sx, sy);
        for (int i = 0; i < bodies.size(); i++) {
            var body = bodies.get(i);
            next.globes.add(new Globe(body.id(), view.spheres().get(i),
                    PlanetFrame.primeMeridian(system, body, body == focusBody ? focusTime : now)));
        }
        boolean fullSystem = !satellites.isEmpty();
        for (var satellite : satellites) {
            var offset = vector(system.bodyState(satellite.parent(), now).position());
            boolean targeted = data.target() != null && satellite.body().equals(data.target().body());
            next.path(satellite.points(), offset, targeted ? 0xff966680 : SATELLITE, 1, false);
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
                drawTrack(next, cached.track(), SECONDARY, 1, false);
            }
        }
        if (data.current() != null) {
            drawTrack(next, data.current().coast(), 0, 2, true);
            addMarkers(next, data.current().coast(), false, false, data, now);
        }
        if (data.destination() != null) {
            drawTrack(next, data.destination().coast(), TARGET, 2, false);
            addMarkers(next, data.destination().coast(), true, false, data, now);
            if (data.destination().preview() != null) {
                drawTrack(next, data.destination().preview(), TARGET, 2, false);
                addMarkers(next, data.destination().preview(), true, true, data, now);
            }
        }
        if (data.current() != null && data.current().preview() != null) {
            drawTrack(next, data.current().preview(), NODE, 2, false);
            addMarkers(next, data.current().preview(), false, true, data, now);
        }
        if (data.approach() != null) {
            var approach = data.approach();
            var label = text("closest_mark", distance(approach.distance()), duration(approach.seconds() - now));
            next.mark(approach.shipPosition(), new MarkerKey("closest", 0, false, false),
                    label, TARGET, Priority.APPROACH, data.nodeSelected() && data.current().preview() != null);
            next.mark(approach.targetPosition(), new MarkerKey("closest", 1, false, false),
                    label, TARGET, Priority.APPROACH, false);
            next.dash(approach.shipPosition(), approach.targetPosition());
        }
        if (data.current() != null && data.current().nodePosition() != null && data.node() != null) {
            next.mark(data.current().nodePosition(), MarkerKey.NODE, text("node_marker", duration(data.node().seconds() - now)),
                    NODE, Priority.NODE, data.nodeSelected());
        }
        positions.forEach((id, point) -> {
            if (!id.equals(data.selected()) && !id.equals(targetShip)) {
                next.ship(point, id, false, false);
            }
        });
        var targetPosition = positions.get(targetShip);
        if (targetPosition != null) {
            next.ship(targetPosition, targetShip, false, true);
        }
        var selectedPosition = positions.get(data.selected());
        if (selectedPosition != null) {
            next.ship(selectedPosition, data.selected(), true, false);
        }
        var hoveredShip = next.shipAt(mouseX, mouseY);
        var hoveredMarker = hoveredShip == null ? next.markerAt(mouseX, mouseY) : null;
        var hoveredBody = hoveredShip == null && hoveredMarker == null ? next.bodyAt(mouseX, mouseY) : null;
        if (hoveredBody != null) {
            next.drawSoi(hoveredBody, system.sphereOfInfluence(hoveredBody));
        }
        renderer.render(gui, area, view, next.globes, next.strokes, now,
                ShipClientConfig.NIGHT_SIDE_BRIGHTNESS.get().floatValue());
        var flybyLabel = flyby == null ? null : text("flyby_view", bodyName(focusBody.id()), duration(focusTime - now));
        next.overlay(gui, font, hoveredBody, hoveredShip, hoveredMarker, data.selectedMarker(), flybyLabel);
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

    private void drawTrack(Frame frame, Track<ResourceLocation> track, int color, float width, boolean pickable) {
        // Planned departures use amber. Subsequent legs use the color of the attracting body.
        boolean departure = true;
        for (var leg : track.legs()) {
            int ink = color == 0 || color == NODE && !departure ? bodyColors.get(leg.conic().center()) : color;
            frame.path(leg.points(), OrbitVector.ZERO, ink, width, pickable);
            departure = false;
        }
    }

    private static void addMarkers(Frame frame, Track<ResourceLocation> track, boolean target, boolean planned,
                                   Data data, double now) {
        for (var marker : track.markers()) {
            String time = duration(marker.seconds() - now);
            var key = new MarkerKey(marker.kind().name(), marker.leg(), planned, target);
            boolean show = planned && !target && data.nodeSelected();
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
            frame.mark(marker.position(), key, label, ink, priority, show);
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

    double orbitAt(double x, double y, double earliest, double latest) {
        return frame == null ? Double.NaN : frame.orbitAt(x, y, earliest, latest);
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
                @Nullable ManeuverNode node, boolean nodeSelected, @Nullable MarkerKey selectedMarker) {}

    record MarkerKey(String kind, int leg, boolean planned, boolean target) {
        static final MarkerKey NODE = new MarkerKey("node", 0, false, false);
    }

    private record Satellite(ResourceLocation body, ResourceLocation parent, List<OrbitalMapForecast.Point> points) {}
    private record Background(Orbit orbit, double seconds, Track<ResourceLocation> track) {}
    private record TimedStroke(Segment segment, double from, double to) {}
    private record Mark(Point point, MarkerKey key, Component text, int color, Priority priority, boolean show) {}
    private record ShipIcon(Point point, UUID id, int color, int radius) {}

    private static final class Frame {
        private final OrbitalMapViewport view;
        private final PixelRect area;
        private final Rect bounds;
        private final double sx;
        private final double sy;
        private final List<Globe> globes = new ArrayList<>();
        private final List<Stroke> strokes = new ArrayList<>();
        private final List<TimedStroke> tracks = new ArrayList<>();
        private final List<Mark> marks = new ArrayList<>();
        private final List<ShipIcon> ships = new ArrayList<>();

        Frame(OrbitalMapViewport view, PixelRect area, Rect bounds, double sx, double sy) {
            this.view = view;
            this.area = area;
            this.bounds = bounds;
            this.sx = sx;
            this.sy = sy;
        }

        void path(List<OrbitalMapForecast.Point> samples, OrbitVector offset, int color, float width, boolean pickable) {
            for (int i = 1; i < samples.size(); i++) {
                var before = samples.get(i - 1);
                var after = samples.get(i);
                var segment = line(before.position().add(offset), after.position().add(offset), color, width);
                if (pickable && segment != null) {
                    tracks.add(new TimedStroke(segment, before.seconds(), after.seconds()));
                }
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

        double orbitAt(double x, double y, double earliest, double latest) {
            if (!contains(x, y)) {
                return Double.NaN;
            }
            double px = pixelX(x);
            double py = pixelY(y);
            double nearest = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS;
            double time = Double.NaN;
            for (var track : tracks) {
                var segment = track.segment();
                double fraction = segment.fraction(px, py);
                var point = segment.at(fraction);
                double error = point.distanceSquared(px, py);
                double seconds = track.from() + (track.to() - track.from()) * segment.worldFraction(fraction);
                if (error <= nearest && seconds >= earliest && seconds <= latest && !view.hidden(point)) {
                    nearest = error;
                    time = seconds;
                }
            }
            return time;
        }

        void overlay(GuiGraphics gui, Font font, @Nullable ResourceLocation hoveredBody, @Nullable UUID hoveredShip,
                     @Nullable MarkerKey hoveredMarker, @Nullable MarkerKey selectedMarker, @Nullable Component flybyLabel) {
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
                int radius = mark.key().equals(MarkerKey.NODE) ? 3 : 2;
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
                default -> {
                    for (int row = -radius; row <= radius; row++) {
                        int extent = radius - Math.abs(row);
                        gui.hLine(x - extent, x + extent, y + row, mark.color());
                    }
                }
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
