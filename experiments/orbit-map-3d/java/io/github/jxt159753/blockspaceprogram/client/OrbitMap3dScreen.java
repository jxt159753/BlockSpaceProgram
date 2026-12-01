package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Globe;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.PixelRect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapRenderer.Stroke;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Priority;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Request;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Point;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Segment;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapViewport.Sphere;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitMap3dPlan;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitMap3dPlan.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitMap3dScenario;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class OrbitMap3dScreen extends Screen {
    private static final int BORDER = 0xff263b53;
    private static final int TEXT = 0xffe2eefc;
    private static final int MUTED = 0xffa4b8cf;
    private static final int PARKING = 0xff6f96b9;
    private static final int OUTBOUND = 0xffffbf68;
    private static final int FLYBY = 0xff6cebc7;
    private static final int RETURN = 0xffb8a4ff;
    private static final int SECONDARY = 0x647892ae;
    private static final int TARGET = 0xfff095c3;
    private static final int[] HANDLE_COLORS = {0xff6bf299, 0xffc8a8ff, 0xff63dcff};
    private static final int LEFT = 12;
    private static final int TOP = 50;
    private final OrbitalMapRenderer renderer = new OrbitalMapRenderer();
    private final List<ManeuverNode> burns = new ArrayList<>();
    private Mode mode;
    private OrbitMap3dScenario.Scene scene;
    private OrbitMap3dPlan coast;
    private OrbitMap3dPlan plan;
    private List<OrbitMap3dPlan> secondaryPlans;
    private List<Vec3> lunarOrbit;
    private List<Vec3> ships;
    private List<Globe> globes;
    private List<Sphere> spheres;
    private Vec3 focus;
    private double yaw;
    private double pitch;
    private double distance;
    private double desiredDistance;
    private double minDistance;
    private int selected;
    private int targetShip;
    private List<MarkedEvent> events;
    private OrbitalPlanner.Approach approach;
    private Hit selectedMarker;
    private int right;
    private int bottom;
    private Frame frame;
    private Hit drag;
    private long lastClickNanos;
    private Hit lastClick;
    long renderNanos;

    OrbitMap3dScreen(Mode mode) {
        super(label("title"));
        show(mode);
    }

    static Component label(String key, Object... args) {
        return Component.translatable("orbit_map_3d.blockspaceprogram." + key, args);
    }

    @Override
    protected void init() {
        right = width - 24 - Math.clamp(width / 3, 164, 223);
        bottom = height - 30;
        int x = LEFT;
        for (var choice : Mode.values()) {
            int size = Math.max(70, font.width(label(choice.key)) + 18);
            addRenderableWidget(Button.builder(label(choice.key), button -> show(choice)).bounds(x, 24, size, 19).build());
            x += size + 5;
        }
        int sidebar = right + 12;
        int buttonWidth = (width - sidebar - LEFT - 4) / 2;
        addRenderableWidget(Button.builder(label("reset"), button -> resetCamera())
                .bounds(sidebar, 24, buttonWidth, 19).build());
        addRenderableWidget(Button.builder(label("encounter"), button -> focusGlobe(1, 112_000))
                .bounds(sidebar + buttonWidth + 4, 24, buttonWidth, 19).build());
    }

    void show(Mode next) {
        mode = next;
        scene = switch (mode) {
            case TRANSFER -> OrbitMap3dScenario.transfer();
            case PICKING -> OrbitMap3dScenario.picking();
            case LOAD -> OrbitMap3dScenario.load();
        };
        burns.clear();
        burns.addAll(scene.burns());
        coast = OrbitMap3dPlan.calculate(scene.system(), scene.ship(), 0, List.of());
        var plans = new ArrayList<OrbitMap3dPlan>();
        var positions = new ArrayList<Vec3>();
        positions.add(scene.system().absoluteState(scene.ship(), 0).position());
        for (var orbit : scene.otherShips()) {
            plans.add(OrbitMap3dPlan.calculate(scene.system(), orbit, 0, List.of()));
            positions.add(scene.system().absoluteState(orbit, 0).position());
        }
        secondaryPlans = List.copyOf(plans);
        ships = List.copyOf(positions);
        var lunar = new ArrayList<Vec3>(97);
        var moonOrbit = scene.system().body(OrbitalSystem.MOON).orbit();
        double lunarPeriod = moonOrbit.elements().period(scene.system().body(moonOrbit.center()).gravitationalParameter());
        for (int i = 0; i <= 96; i++) {
            lunar.add(scene.system().bodyState(OrbitalSystem.MOON, lunarPeriod * i / 96).position());
        }
        lunarOrbit = List.copyOf(lunar);
        selected = mode == Mode.PICKING ? 0 : -1;
        targetShip = 0;
        recalculate();
        double moonTime = mode == Mode.TRANSFER ? plan.markers().stream()
                .filter(marker -> marker.body().equals(OrbitalSystem.MOON) && marker.kind() == Kind.PERIAPSIS)
                .findFirst().map(OrbitMap3dPlan.Marker::seconds).orElse(0.0) : 0;
        globes = scene.system().bodies().stream().map(body -> {
            double time = body.id().equals(OrbitalSystem.MOON) ? moonTime : 0;
            return new Globe(body.id(), new Sphere(OrbitalMapOrbits.vector(scene.system().bodyState(body.id(), time).position()), body.radius()),
                    PlanetFrame.primeMeridian(scene.system(), body, time));
        }).toList();
        spheres = globes.stream().map(Globe::sphere).toList();
        frame = null;
        drag = null;
        resetCamera();
    }

    private void recalculate() {
        plan = OrbitMap3dPlan.calculate(scene.system(), scene.ship(), 0, burns);
        var markers = new ArrayList<MarkedEvent>();
        for (var marker : plan.markers()) {
            markers.add(new MarkedEvent(marker, false));
        }
        approach = null;
        if (targetShip > 0) {
            for (var marker : secondaryPlans.get(targetShip - 1).markers()) {
                markers.add(new MarkedEvent(marker, true));
            }
            approach = plan.closestTo(scene.system(), scene.otherShips().get(targetShip - 1));
        }
        events = List.copyOf(markers);
        selectedMarker = null;
    }

    private void resetCamera() {
        yaw = -1.54;
        pitch = 0.92;
        switch (mode) {
            case TRANSFER -> {
                focus = OrbitalMapOrbits.minecraftVector(spheres.get(1).center().scale(0.45));
                minDistance = 52_000;
                distance = desiredDistance = 970_000;
            }
            case PICKING -> focusGlobe(0, 222_000);
            case LOAD -> focusGlobe(0, 2_350_000);
        }
    }

    void focusGlobe(int index, double cameraDistance) {
        Sphere sphere = spheres.get(index);
        focus = OrbitalMapOrbits.minecraftVector(sphere.center());
        minDistance = sphere.radius() * 1.12;
        distance = desiredDistance = Math.max(minDistance, cameraDistance);
    }

    void focusDaySide() {
        yaw = Math.PI / 2;
        pitch = 0.55;
        focusGlobe(0, 222_000);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        renderer.close();
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        long start = System.nanoTime();
        gui.fillGradient(0, 0, width, height, 0xff101a2a, 0xff0a101c);
        if (right <= LEFT || bottom <= TOP) {
            return;
        }
        double sx = minecraft.getMainRenderTarget().viewWidth / (double) width;
        double sy = minecraft.getMainRenderTarget().viewHeight / (double) height;
        int left = (int) Math.round(LEFT * sx);
        int top = (int) Math.round(TOP * sy);
        var area = new PixelRect(left, top, (int) Math.round(right * sx) - left, (int) Math.round(bottom * sy) - top);
        distance += (desiredDistance - distance) * 0.24;
        var view = OrbitalMapViewport.lookingAt(area.width(), area.height(), OrbitalMapOrbits.vector(focus), distance, yaw, pitch, spheres);
        var next = new Frame(view, area, sx, sy);
        next.overview = lunarOrbit.stream().allMatch(position -> {
            var projected = view.project(OrbitalMapOrbits.vector(position));
            return projected != null && view.contains(projected);
        });
        for (int i = 0; i < secondaryPlans.size(); i++) {
            boolean target = i + 1 == targetShip;
            if (target || !next.overview) {
                int before = next.strokes.size();
                for (var leg : secondaryPlans.get(i).legs()) {
                    next.path(leg.points(), target ? TARGET : SECONDARY, target ? 2 : 1, 0, 0);
                }
                if (!target && next.strokes.size() > before) {
                    next.secondaryTracks++;
                }
            }
        }
        for (var leg : coast.legs()) {
            if (mode != Mode.TRANSFER || leg.center().equals(OrbitalSystem.MOTHER_PLANET)) {
                next.path(leg.points(), PARKING, 2, leg.from(), leg.to());
            }
        }
        boolean returning = false;
        for (var leg : plan.legs()) {
            if (leg.planned()) {
                boolean moon = leg.center().equals(OrbitalSystem.MOON);
                next.path(leg.points(), moon ? FLYBY : returning ? RETURN : OUTBOUND, 2, leg.from(), leg.to());
                returning |= moon;
            }
        }
        for (int i = 0; i < plan.nodes().size(); i++) {
            var node = plan.nodes().get(i);
            next.mark(node.position(), new Hit(Type.NODE, i, node.burn().seconds()), 0xfffff2d1, i == selected ? 3 : 1);
            if (i == selected) {
                next.handles(node);
            }
        }
        for (int i = 0; i < events.size(); i++) {
            var event = events.get(i);
            var marker = event.marker();
            next.mark(marker.position(), new Hit(Type.EVENT, i, marker.seconds()),
                    event.target() ? TARGET : color(marker.kind()), 1);
        }
        if (approach != null) {
            next.approach(approach);
        }
        for (int i = 0; i < ships.size(); i++) {
            next.mark(ships.get(i), new Hit(Type.SHIP, i, 0),
                    i == 0 ? 0xffe4f6ff : i == targetShip ? TARGET : 0xcc7c9db8, i == 0 || i == targetShip ? 2 : 0);
        }
        frame = next;
        Hit hover = frame.pick(mouseX, mouseY, true);
        if (hover != null && hover.type() == Type.GLOBE) {
            next.soi(hover.index());
        }
        renderer.render(gui, area, view, globes, next.strokes, ClientOrbitalState.orbitSeconds(partialTick), 0);
        renderOverlay(gui, next, hover, mouseX, mouseY);
        renderPanel(gui);
        super.render(gui, mouseX, mouseY, partialTick);
        renderNanos = System.nanoTime() - start;
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float delta) {
    }

    private void renderOverlay(GuiGraphics gui, Frame frame, @Nullable Hit hover, int mouseX, int mouseY) {
        gui.renderOutline(LEFT - 1, TOP - 1, right - LEFT + 2, bottom - TOP + 2, BORDER);
        gui.enableScissor(LEFT, TOP, right, bottom);
        var requests = new ArrayList<Request>();
        var blockers = new ArrayList<Rect>();
        for (int i = 0; i < globes.size(); i++) {
            Globe globe = globes.get(i);
            var bounds = frame.globeRect(globe.sphere());
            if (bounds != null) {
                blockers.add(bounds);
                boolean hovered = hover != null && hover.type() == Type.GLOBE && hover.index() == i;
                var text = hovered ? hoverText(hover) : bodyName(globe.id());
                requests.add(labelAt(text, Priority.BODY, hovered ? 0xffa3e2ff : TEXT, bounds));
            }
        }
        for (var mark : frame.marks) {
            var hit = mark.hit();
            int x = frame.guiX(mark.point());
            int y = frame.guiY(mark.point());
            int radius = mark.radius();
            Rect anchor = Rect.at(x - radius, y - radius, 1 + 2 * radius, 1 + 2 * radius);
            blockers.add(anchor);
            if (hit.type() == Type.NODE) {
                diamond(gui, x, y, radius + 1, 0xff0b1523);
                diamond(gui, x, y, radius, mark.color());
            } else {
                if (radius > 0) {
                    var outline = anchor.inflate(1);
                    gui.fill(outline.left(), outline.top(), outline.right(), outline.bottom(), 0xff0b1523);
                }
                gui.fill(anchor.left(), anchor.top(), anchor.right(), anchor.bottom(), mark.color());
            }
            boolean active = hit.type() == Type.NODE && hit.index() == selected;
            boolean selectedEvent = hit.equals(selectedMarker);
            boolean belongsToNode = hit.type() == Type.EVENT && belongsToSelectedNode(events.get(hit.index()));
            if (hit.equals(hover) || active || selectedEvent || belongsToNode) {
                var text = active && !hit.equals(hover) ? label("node_number", selected + 1) : hoverText(hit);
                requests.add(labelAt(text, priority(hit), mark.color() | 0xff000000, anchor));
            }
        }
        if (hover != null && hover.type() == Type.PATH) {
            requests.add(labelAt(hoverText(hover), Priority.SHIP, MUTED, Rect.at(mouseX, mouseY, 1, 1)));
        }
        frame.labels = OrbitalMapLabels.place(new Rect(LEFT, TOP, right, bottom), requests, blockers, frame::crossesOrbit);
        for (var label : frame.labels) {
            gui.drawString(font, label.text(), label.bounds().left(), label.bounds().top(), label.color(), true);
        }
        gui.disableScissor();
        gui.drawString(font, getTitle(), LEFT, 9, TEXT, false);
        gui.drawString(font, label("controls"), LEFT, bottom + 10, MUTED, false);
    }

    private Request labelAt(Component content, Priority priority, int color, Rect anchor) {
        return new Request(content, priority, color, OrbitalMapLabels.around(anchor, font.width(content) + 1, font.lineHeight + 1));
    }

    private static void diamond(GuiGraphics gui, int x, int y, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int extent = radius - Math.abs(dy);
            gui.fill(x - extent, y + dy, x + extent + 1, y + dy + 1, color);
        }
    }

    private boolean belongsToSelectedNode(MarkedEvent event) {
        if (event.target() || selected < 0 || selected >= plan.nodes().size()) {
            return false;
        }
        double time = event.marker().seconds();
        return time >= plan.nodes().get(selected).burn().seconds()
                && (selected + 1 == plan.nodes().size() || time < plan.nodes().get(selected + 1).burn().seconds());
    }

    private Priority priority(Hit hit) {
        return switch (hit.type()) {
            case NODE, HANDLE -> Priority.NODE;
            case APPROACH -> Priority.APPROACH;
            case EVENT -> switch (events.get(hit.index()).marker().kind()) {
                case ENTRY, EXIT -> Priority.SOI;
                case APOAPSIS, PERIAPSIS -> Priority.APSIS;
                case IMPACT -> Priority.IMPACT;
            };
            case GLOBE -> Priority.BODY;
            default -> Priority.SHIP;
        };
    }

    private void renderPanel(GuiGraphics gui) {
        int left = right + 12;
        gui.fill(left, TOP, width - LEFT, bottom, 0xff111e30);
        gui.renderOutline(left, TOP, width - LEFT - left, bottom - TOP, BORDER);
        int x = left + 10;
        int y = TOP + 11;
        gui.drawString(font, label("flight_plan"), x, y, TEXT, false);
        y += 17;
        if (mode == Mode.TRANSFER) {
            y = key(gui, x, y, PARKING, "leg_parking");
            y = key(gui, x, y, OUTBOUND, "leg_transfer");
            y = key(gui, x, y, FLYBY, "leg_flyby");
            y = key(gui, x, y, RETURN, "leg_return");
            for (var marker : plan.markers()) {
                if (marker.kind() == Kind.ENTRY || marker.kind() == Kind.EXIT || marker.kind() == Kind.IMPACT) {
                    gui.drawString(font, label("event_time", shortEvent(marker.kind()), time(marker.seconds())),
                            x, y + 4, MUTED, false);
                    y += 12;
                }
            }
            y += 3;
        }
        if (selected >= 0 && selected < plan.nodes().size()) {
            var node = plan.nodes().get(selected).burn();
            gui.hLine(x, width - LEFT - 11, y + 2, BORDER);
            y += 11;
            gui.drawString(font, label("node_time", selected + 1, plan.nodes().size(), time(node.seconds())), x, y, TEXT, false);
            y += 14;
            gui.drawString(font, label("delta_v", decimal(node.deltaV().length())), x, y, TEXT, false);
            y += 17;
            double[] axes = {node.deltaV().x, node.deltaV().y, node.deltaV().z};
            for (int i = 0; i < axes.length; i++) {
                gui.drawString(font, label("axis_value_" + i, decimal(axes[i])), x, y, HANDLE_COLORS[i], false);
                y += 13;
            }
        }
        if (mode == Mode.LOAD) {
            gui.drawString(font, targetShip == 0 ? label("target_hint") : label("target_ship", targetShip + 1),
                    x, bottom - 36, MUTED, false);
            gui.drawString(font, label("load_counts", globes.size(), ships.size(), plan.nodes().size()),
                    x, bottom - 21, MUTED, false);
        }
    }

    private int key(GuiGraphics gui, int x, int y, int color, String description) {
        gui.fill(x, y + 3, x + 12, y + 5, color);
        gui.drawString(font, label(description), x + 18, y, TEXT, false);
        return y + 13;
    }

    private Component hoverText(Hit hit) {
        return switch (hit.type()) {
            case GLOBE -> {
                Globe globe = globes.get(hit.index());
                double radius = scene.system().sphereOfInfluence(globe.id());
                yield Double.isFinite(radius) ? label("soi", bodyName(globe.id()), decimal(radius / 1000))
                        : bodyName(globe.id());
            }
            case HANDLE -> label("handle_" + hit.index());
            case NODE -> label("node_time", hit.index() + 1, plan.nodes().size(), time(hit.seconds()));
            case SHIP -> label("ship", hit.index() + 1);
            case PATH -> label("track_time", time(hit.seconds()));
            case APPROACH -> label("approach", decimal(approach.distance() / 1_000), time(hit.seconds()));
            case EVENT -> {
                var marker = events.get(hit.index()).marker();
                var text = shortEvent(marker.kind());
                yield marker.kind() == Kind.APOAPSIS || marker.kind() == Kind.PERIAPSIS
                        ? label("apsis_tip", text, decimal(marker.altitude() / 1000), time(marker.seconds()))
                        : label("event_tip", text, bodyName(marker.body()), time(marker.seconds()));
            }
            case CAMERA -> null;
        };
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        if (frame == null || !frame.contains(x, y) || button > 2) {
            return false;
        }
        if (button == 2) {
            Hit ship = frame.pickMark(x, y, Type.SHIP);
            if (ship != null && ship.index() > 0) {
                targetShip = targetShip == ship.index() ? 0 : ship.index();
                recalculate();
                return true;
            }
            return false;
        }
        Hit hit = button == 0 ? frame.pick(x, y, true) : null;
        if (hit != null && (hit.type() == Type.GLOBE || hit.type() == Type.SHIP)) {
            long now = System.nanoTime();
            if (hit.equals(lastClick) && now - lastClickNanos < 350_000_000) {
                if (hit.type() == Type.GLOBE) {
                    focusGlobe(hit.index(), spheres.get(hit.index()).radius() * 4);
                } else {
                    focus = ships.get(hit.index());
                    minDistance = 2_000;
                    distance = desiredDistance = 85_000;
                }
            }
            lastClick = hit;
            lastClickNanos = now;
        }
        drag = new Hit(Type.CAMERA, 0, 0);
        if (hit != null && hit.type() == Type.PATH && burns.size() < 8) {
            if (burns.stream().noneMatch(node -> Math.abs(node.seconds() - hit.seconds()) < 1)) {
                var burn = new ManeuverNode(Math.max(1, hit.seconds()), Vec3.ZERO);
                burns.add(burn);
                burns.sort(Comparator.comparingDouble(ManeuverNode::seconds));
                selected = burns.indexOf(burn);
                recalculate();
            }
        } else if (hit != null && (hit.type() == Type.NODE || hit.type() == Type.HANDLE)) {
            drag = hit;
            if (hit.type() == Type.NODE) {
                selected = hit.index();
            }
        } else if (hit != null && (hit.type() == Type.EVENT || hit.type() == Type.APPROACH)) {
            selectedMarker = hit.equals(selectedMarker) ? null : hit;
            drag = null;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (drag == null || frame == null) {
            return super.mouseDragged(x, y, button, dx, dy);
        }
        if (drag.type() == Type.CAMERA) {
            yaw = Math.IEEEremainder(yaw - dx * 0.009, Math.PI * 2);
            pitch = Math.clamp(pitch + dy * 0.009, -1.53, 1.53);
        } else if (drag.type() == Type.HANDLE && selected < plan.nodes().size()) {
            var old = burns.get(selected);
            int axis = drag.index() / 2;
            double sign = drag.index() % 2 == 0 ? 1 : -1;
            var line = frame.axes[drag.index()];
            if (line != null) {
                double ux = line.b().x() - line.a().x();
                double uy = line.b().y() - line.a().y();
                double magnitude = Math.hypot(ux, uy);
                if (magnitude > 0) {
                    double change = sign * 0.33 * (dx * frame.sx * ux + dy * frame.sy * uy) / magnitude;
                    double[] v = {old.deltaV().x, old.deltaV().y, old.deltaV().z};
                    v[axis] = Math.clamp(v[axis] + change, -450, 450);
                    updateBurn(new ManeuverNode(old.seconds(), new Vec3(v[0], v[1], v[2])));
                }
            }
        } else if (drag.type() == Type.NODE) {
            Hit next = frame.pick(x, y, false);
            if (next != null && next.type() == Type.PATH) {
                double from = selected == 0 ? 1 : burns.get(selected - 1).seconds() + 1;
                double to = selected + 1 == burns.size() ? 24 * 3600 : burns.get(selected + 1).seconds() - 1;
                updateBurn(new ManeuverNode(Math.clamp(next.seconds(), from, to), burns.get(selected).deltaV()));
            }
        }
        return true;
    }

    private void updateBurn(ManeuverNode node) {
        var old = burns.set(selected, node);
        try {
            recalculate();
        } catch (IllegalArgumentException e) {
            // A zero-tangential-speed burn has no conic. Keep the last renderable edit.
            burns.set(selected, old);
        }
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (drag != null) {
            drag = null;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (frame != null && frame.contains(x, y)) {
            desiredDistance = Math.clamp(desiredDistance * Math.pow(0.83, scrollY), minDistance, 4_500_000);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    Frame frame() {
        return frame;
    }

    OrbitMap3dPlan plan() {
        return plan;
    }

    int shipCount() {
        return ships.size();
    }

    private static Component bodyName(ResourceLocation body) {
        return label(body.equals(OrbitalSystem.MOTHER_PLANET) ? "home" : body.equals(OrbitalSystem.MOON) ? "moon" : "outer");
    }

    private Component shortEvent(Kind kind) {
        return label("event_" + kind.name().toLowerCase(Locale.ROOT));
    }

    private static int color(Kind kind) {
        return switch (kind) {
            case ENTRY -> FLYBY;
            case EXIT -> RETURN;
            case IMPACT -> 0xffff8a82;
            case PERIAPSIS, APOAPSIS -> 0xffc2d8f3;
        };
    }

    private static String decimal(double amount) {
        return String.format(Locale.ROOT, "%.1f", amount);
    }

    private static String time(double seconds) {
        return "%d:%02d".formatted((int) seconds / 60, (int) seconds % 60);
    }

    enum Mode {
        TRANSFER("transfer"), PICKING("picking"), LOAD("load");

        private final String key;

        Mode(String key) {
            this.key = key;
        }
    }

    enum Type { HANDLE, NODE, PATH, APPROACH, EVENT, GLOBE, SHIP, CAMERA }

    record Hit(Type type, int index, double seconds) {}

    record Mark(Point point, Hit hit, int color, int radius) {}

    private record MarkedEvent(OrbitMap3dPlan.Marker marker, boolean target) {}

    record TimedStroke(Segment segment, double from, double to) {}

    final class Frame {
        final OrbitalMapViewport view;
        final PixelRect area;
        final double sx;
        final double sy;
        final List<Stroke> strokes = new ArrayList<>();
        final List<TimedStroke> tracks = new ArrayList<>();
        final List<Mark> marks = new ArrayList<>();
        List<OrbitalMapLabels.Placed> labels = List.of();
        boolean overview;
        int secondaryTracks;
        final Segment[] axes = new Segment[6];

        Frame(OrbitalMapViewport view, PixelRect area, double sx, double sy) {
            this.view = view;
            this.area = area;
            this.sx = sx;
            this.sy = sy;
        }

        void path(List<Vec3> path, int color, float width, double from, double to) {
            double step = (to - from) / (path.size() - 1);
            for (int i = 1; i < path.size(); i++) {
                var segment = view.project(OrbitalMapOrbits.vector(path.get(i - 1)), OrbitalMapOrbits.vector(path.get(i)));
                if (segment != null) {
                    strokes.add(new Stroke(segment, color, width));
                    if (to > from) {
                        tracks.add(new TimedStroke(segment, from + step * (i - 1), from + step * i));
                    }
                }
            }
        }

        void mark(Vec3 position, Hit hit, int color, int radius) {
            var point = view.project(OrbitalMapOrbits.vector(position));
            if (point != null && view.contains(point) && !view.hidden(point)) {
                marks.add(new Mark(point, hit, color, radius));
            }
        }

        void approach(OrbitalPlanner.Approach approach) {
            Vec3 a = approach.shipPosition();
            Vec3 b = approach.targetPosition();
            mark(a, new Hit(Type.APPROACH, 0, approach.seconds()), TARGET, 1);
            mark(b, new Hit(Type.APPROACH, 1, approach.seconds()), TARGET, 1);
            for (int start = 0; start < 10; start += 2) {
                path(List.of(a.lerp(b, start / 10d), a.lerp(b, (start + 1) / 10d)), TARGET, 1, 0, 0);
            }
        }

        @Nullable
        Rect globeRect(Sphere sphere) {
            var bounds = view.sphereBounds(sphere);
            if (bounds == null) {
                return null;
            }
            return new Rect((int) Math.floor(mouseX((1 + bounds.left()) * view.width() / 2d)),
                    (int) Math.floor(mouseY((1 - bounds.top()) * view.height() / 2d)),
                    (int) Math.ceil(mouseX((1 + bounds.right()) * view.width() / 2d)),
                    (int) Math.ceil(mouseY((1 - bounds.bottom()) * view.height() / 2d)));
        }

        boolean crossesOrbit(Rect bounds) {
            double left = bounds.left() * sx - area.left();
            double top = bounds.top() * sy - area.top();
            var pixels = new Rectangle2D.Double(left, top, (bounds.right() - bounds.left()) * sx,
                    (bounds.bottom() - bounds.top()) * sy);
            for (var stroke : strokes) {
                var line = stroke.segment();
                if (pixels.intersectsLine(line.a().x(), line.a().y(), line.b().x(), line.b().y())) {
                    return true;
                }
            }
            return false;
        }

        void handles(OrbitMap3dPlan.Node node) {
            var point = view.project(OrbitalMapOrbits.vector(node.position()));
            if (point == null || view.hidden(point)) {
                return;
            }
            Vec3[] directions = {node.prograde(), node.normal(), node.radial()};
            double extent = 74 * point.z() / view.focal();
            for (int i = 0; i < axes.length; i++) {
                var end = node.position().add(directions[i / 2].scale(i % 2 == 0 ? extent : -extent));
                var segment = view.project(OrbitalMapOrbits.vector(node.position()), OrbitalMapOrbits.vector(end));
                if (segment != null) {
                    axes[i] = segment;
                    strokes.add(new Stroke(segment, HANDLE_COLORS[i / 2], 2.5f));
                }
                mark(end, new Hit(Type.HANDLE, i, node.burn().seconds()), HANDLE_COLORS[i / 2], 2);
            }
        }

        void soi(int index) {
            var globe = globes.get(index);
            double radius = scene.system().sphereOfInfluence(globe.id());
            if (Double.isFinite(radius)) {
                for (int axis = 0; axis < 3; axis++) {
                    var ring = new ArrayList<Vec3>(65);
                    for (int i = 0; i <= 64; i++) {
                        double a = Math.cos(i * Math.PI / 32) * radius;
                        double b = Math.sin(i * Math.PI / 32) * radius;
                        ring.add(OrbitalMapOrbits.minecraftVector(globe.sphere().center()).add(axis == 0 ? 0 : a, axis == 1 ? 0 : axis == 0 ? a : b,
                                axis == 2 ? 0 : b));
                    }
                    path(ring, 0xff53758f, 1, 0, 0);
                }
            }
        }

        boolean contains(double x, double y) {
            return x >= LEFT && x < right && y >= TOP && y < bottom;
        }

        int guiX(Point point) {
            return (int) Math.round(mouseX(point.x()));
        }

        int guiY(Point point) {
            return (int) Math.round(mouseY(point.y()));
        }

        double mouseX(double pixel) {
            return (pixel + area.left()) / sx;
        }

        double mouseY(double pixel) {
            return (pixel + area.top()) / sy;
        }

        @Nullable
        Hit pickMark(double mouseX, double mouseY, @Nullable Type type) {
            double x = mouseX * sx - area.left();
            double y = mouseY * sy - area.top();
            double nearest = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS + 1e-8;
            Hit hit = null;
            for (var mark : marks) {
                double error = mark.point().distanceSquared(x, y);
                if ((type == null || mark.hit().type() == type) && error <= nearest) {
                    nearest = error;
                    hit = mark.hit();
                }
            }
            return hit;
        }

        @Nullable
        Hit pick(double mouseX, double mouseY, boolean includeMarks) {
            if (!contains(mouseX, mouseY)) {
                return null;
            }
            double x = mouseX * sx - area.left();
            double y = mouseY * sy - area.top();
            double nearest = OrbitalMapViewport.PICK_RADIUS * OrbitalMapViewport.PICK_RADIUS + 1e-8;
            Hit hit = includeMarks ? pickMark(mouseX, mouseY, null) : null;
            if (hit != null) {
                return hit;
            }
            for (int i = 0; i < tracks.size(); i++) {
                var track = tracks.get(i);
                double at = track.segment().fraction(x, y);
                var close = track.segment().at(at);
                double error = close.distanceSquared(x, y);
                if (error <= nearest && view.contains(close) && !view.hidden(close)) {
                    nearest = error;
                    hit = new Hit(Type.PATH, i, track.from() + (track.to() - track.from()) * track.segment().worldFraction(at));
                }
            }
            if (hit == null && includeMarks) {
                int globe = view.pickSphere(x, y);
                if (globe >= 0) {
                    hit = new Hit(Type.GLOBE, globe, 0);
                }
            }
            return hit;
        }
    }
}
