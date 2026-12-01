package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.NODE;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.SHIP;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.TARGET;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Contact;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.MarkerKey;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalShipView;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class OrbitalMapScreen extends Screen {
    private static final int WHITE = 0xffe6f0ff;
    private static final int MUTED = 0xff9fb4cc;
    private static final int PLAN = NODE;
    private static final int AXIS_TOP = 148;
    private static final int AXIS_HEIGHT = 12;
    private static final Direction.Axis[] AXES = Direction.Axis.values();
    private static final String[] AXIS_NAMES = { "prograde", "normal", "radial" };
    private static final int MAP_LEFT = 8;
    private static final int MAP_TOP = 51;
    private static final int BUTTON_Y = 31;
    private static final int BUTTON_HEIGHT = 17;
    private static final long DOUBLE_CLICK_MS = 350;

    private final OrbitalMapScene scene = new OrbitalMapScene();
    private final Map<UUID, OrbitalMapShip> ships = new HashMap<>();
    private final Tooltip manualBurnTip = Tooltip.create(text("manual_burn_tip"));
    private Map<UUID, OrbitalShipView> lastShips = Map.of();
    @Nullable private OrbitalMapShip lastLiveShip;
    @Nullable private OrbitalSystem lastSystem;
    private double lastForecast = Double.NEGATIVE_INFINITY;
    private Rect mapBounds;
    private int panelLeft;
    private int panelWidth;
    private Button shipButton;
    private Button targetButton;
    private Button focusShipButton;
    private Button hohmannButton;
    private Button clearButton;
    private Button executeButton;
    private Button cancelButton;
    @Nullable private TargetMenu menu;
    @Nullable private UUID selectedShip;
    @Nullable private Contact target;
    @Nullable private ManeuverNode draft;
    @Nullable private OrbitalMapForecast<ResourceLocation> forecast;
    @Nullable private OrbitalMapForecast<ResourceLocation> targetForecast;
    @Nullable private Approach approach;
    @Nullable private OrbitalPlanner.TransferWindow window;
    @Nullable private Double phase;
    @Nullable private ManeuverResult feedback;
    @Nullable private Contact lastContact;
    @Nullable private MarkerKey selectedMarker;
    private long lastContactMillis;
    private boolean nodeSelected;
    private boolean awaitingServer;
    private boolean shipPicked;
    private int mapPress = -1;
    private boolean rotating;
    private boolean dragged;
    private int draggingAxis = -1;

    OrbitalMapScreen() {
        super(text("title"));
    }

    @Override
    protected void init() {
        boolean first = mapBounds == null;
        menu = null;
        panelWidth = Math.clamp(width / 3, 139, 210);
        panelLeft = width - panelWidth - 8;
        mapBounds = new Rect(MAP_LEFT, MAP_TOP, panelLeft - 6, height - 31);
        shipButton = addButton("ship_button", 0, BUTTON_Y, this::cycleShip);
        targetButton = addButton("target_button", 1, BUTTON_Y, this::openTargetMenu);
        hohmannButton = addButton("hohmann_button", 0, 198, this::planTransfer);
        hohmannButton.setTooltip(Tooltip.create(text("hohmann_tip")));
        clearButton = addButton("clear_button", 1, 198, () -> setDraft(null));
        executeButton = addButton("execute_button", 0, 218, () -> send(Optional.ofNullable(draft)));
        cancelButton = addButton("cancel_button", 1, 218, () -> send(Optional.empty()));
        addCameraButton("overview", 0, () -> scene.focus(null));
        focusShipButton = addCameraButton("focus_ship", 1, () -> scene.focus(new Contact(null, selectedShip)));
        addCameraButton("focus_body", 2, this::focusBody);
        refresh(true);
        if (first) {
            focusBody();
        }
    }

    private Button addButton(String label, int column, int y, Runnable action) {
        int buttonWidth = (panelWidth - 15) / 2;
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(panelLeft + 6 + column * (buttonWidth + 3), y, buttonWidth, BUTTON_HEIGHT).build());
    }

    private Button addCameraButton(String label, int column, Runnable action) {
        int buttonWidth = (mapBounds.right() - mapBounds.left() - 6) / 3;
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(MAP_LEFT + column * (buttonWidth + 3), BUTTON_Y, buttonWidth, BUTTON_HEIGHT).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void removed() {
        scene.close();
    }

    @Override
    public void tick() {
        refresh(false);
    }

    private void refresh(boolean changed) {
        var system = ClientOrbitalState.system();
        var stored = ClientOrbitalState.ships();
        var live = ClientOrbitalState.liveShip();
        boolean shipsChanged = !lastShips.equals(stored) || lastLiveShip != live;
        if (shipsChanged) {
            ships.clear();
            lastShips = Map.copyOf(stored);
            lastShips.forEach((id, view) -> ships.put(id, OrbitalMapShip.stored(view)));
            if (live != null) {
                UUID id = live.sample().ship();
                ships.put(id, live);
                if (lastLiveShip == null && !shipPicked) {
                    selectShip(id);
                }
            }
            lastLiveShip = live;
        }
        if (selectedShip == null) {
            selectShip(live == null ? sortedShips().stream().findFirst().orElse(null) : live.sample().ship());
        }
        // A handoff can temporarily remove a ship from the stream while its destination loads.
        var selected = selectedView();
        var armed = selected == null ? null : selected.maneuver().orElse(null);
        if (armed != null && draft != null) {
            draft = null;
            nodeSelected = true;
        }
        var node = armed == null ? draft : armed;
        double now = ClientOrbitalState.orbitSeconds(0);
        if (changed || shipsChanged || lastSystem != system || now < lastForecast || now >= lastForecast + 1) {
            lastSystem = system;
            lastForecast = now;
            updateForecast(system, selected, node, now);
        }
        shipButton.active = ships.size() > 1 || selected == null && !ships.isEmpty();
        targetButton.active = true;
        focusShipButton.active = selected != null;
        hohmannButton.active = armed == null && window != null
                && window.node().seconds() <= now + ManeuverNode.MAX_LEAD_SECONDS && window.node().valid();
        clearButton.active = draft != null;
        var budget = burnEstimate(selected, draft);
        boolean liveSelected = selected != null && selected.isLive();
        executeButton.setTooltip(liveSelected ? manualBurnTip : null);
        executeButton.active = !liveSelected && !awaitingServer && armed == null && draft != null && draft.seconds() > now
                && forecast != null && forecast.preview() != null && !forecast.preview().legs().isEmpty()
                && budget != null && budget.supplies(draft.deltaV().length());
        cancelButton.active = !awaitingServer && armed != null;
    }

    private void updateForecast(OrbitalSystem system, @Nullable OrbitalMapShip selected, @Nullable ManeuverNode node, double now) {
        CelestialBody targetBody = target == null || target.body() == null ? null : system.findBody(target.body());
        var targetShip = target == null ? null : ships.get(target.ship());
        var selectedOrbit = selected == null ? null : selected.orbit();
        var targetOrbit = targetBody != null ? targetBody.orbit() : targetShip == null ? null : targetShip.orbit();
        var current = selectedOrbit == null ? null : new OrbitalMapOrbits(system, selectedOrbit);
        var destination = targetOrbit == null ? null : new OrbitalMapOrbits(system, targetOrbit);
        var reference = destination == null ? OrbitVector.NORTH : destination.normal();
        forecast = current == null ? null : OrbitalMapForecast.calculate(current, selected.isLive(),
                OrbitalMapOrbits.maneuver(node), reference, now);
        targetForecast = targetShip == null || destination == null ? null
                : OrbitalMapForecast.calculate(destination, targetShip.isLive(),
                        OrbitalMapOrbits.maneuver(targetShip.maneuver().orElse(null)),
                        current == null ? OrbitVector.NORTH : current.normal(), now);
        window = current == null || destination == null ? null : OrbitalPlanner.hohmann(system, selectedOrbit, targetOrbit, now);
        phase = current == null || destination == null || window != null ? null
                : OrbitalPlanner.circularPhase(system, selectedOrbit, targetOrbit, now);
        approach = null;
        if (forecast != null) {
            if (targetBody != null) {
                approach = OrbitalMapForecast.closest(forecast.planned(),
                        seconds -> OrbitalMapOrbits.motion(system.bodyState(targetBody.id(), seconds)), targetBody.radius());
            } else if (targetForecast != null) {
                var targetPath = OrbitalMapForecast.ephemeris(destination, targetShip.isLive(),
                        OrbitalMapOrbits.maneuver(targetShip.maneuver().orElse(null)), now, forecast.planned().to());
                approach = OrbitalMapForecast.closest(forecast.planned(), targetPath);
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        double now = ClientOrbitalState.orbitSeconds(partialTick);
        graphics.fill(0, 0, width, height, 0xff0a111d);
        graphics.fill(0, 0, width, 23, 0xff1b2b42);
        graphics.drawString(font, title, 8, 8, WHITE);
        var clock = text("clock", duration(now));
        graphics.drawString(font, clock, width - 8 - font.width(clock), 8, MUTED);
        var selected = selectedView();
        var node = selected == null ? draft : selected.maneuver().orElse(draft);
        var data = new OrbitalMapScene.Data(selectedShip, target, forecast, targetForecast, approach, node, nodeSelected, selectedMarker);
        var main = minecraft.getMainRenderTarget();
        scene.render(graphics, font, mapBounds, main.viewWidth / (double) width, main.viewHeight / (double) height,
                mouseX, mouseY, ClientOrbitalState.system(), ships, data, now);
        graphics.renderOutline(mapBounds.left() - 1, mapBounds.top() - 1, mapBounds.right() - mapBounds.left() + 2,
                Math.max(1, mapBounds.bottom() - mapBounds.top() + 2), 0xff32455d);
        graphics.fill(panelLeft, 28, panelLeft + panelWidth, height - 3, 0xff142033);
        graphics.renderOutline(panelLeft, 28, panelWidth, height - 31, 0xff32455d);
        drawPanel(graphics, now);
        drawText(graphics, text("map_controls"), 8, height - 24, width - 16, MUTED);
        drawText(graphics, text("view_controls"), 8, height - 12, width - 16, MUTED);
        if (feedback != null) {
            drawText(graphics, text("result." + feedback.name().toLowerCase(Locale.ROOT)), MAP_LEFT + 6, MAP_TOP + 6,
                    mapBounds.right() - MAP_LEFT - 12, PLAN);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        FlightCaptionClient.render(graphics);
    }

    private void drawPanel(GuiGraphics graphics, double now) {
        var system = ClientOrbitalState.system();
        var selected = selectedView();
        if (selected == null) {
            panelLine(graphics, text("empty"), 54, MUTED);
            return;
        }
        var orbit = selected.orbit();
        var body = system.body(selected.center());
        var elements = orbit == null ? null : orbit.elements();
        boolean live = selected.isLive();
        double altitude = live ? selected.position(system, now).distanceTo(system.bodyState(body.id(), now).position()) - body.radius()
                : system.relativeState(orbit, now).position().length() - body.radius();
        var altitudeText = text("altitude", altitude(altitude, live));
        panelLine(graphics, text("selected", shortId(selectedShip), bodyName(body.id())), 52, SHIP);
        if (elements == null) {
            panelLine(graphics, text(selected.status() == OrbitalMapShip.FlightStatus.LANDED ? "landed" : "vertical_flight"), 64, WHITE);
            panelLine(graphics, altitudeText, 76, WHITE);
        } else {
            double periapsis = elements.periapsis() - body.radius();
            boolean showPeriapsis = !live || periapsis >= 0;
            panelPair(graphics, showPeriapsis ? text("periapsis", altitude(periapsis, live)) : altitudeText,
                    text("apoapsis", altitude(elements.apoapsis() - body.radius(), live)), 64);
            var impact = forecast == null ? null : forecast.coast().impact();
            var period = text("period", duration(elements.period(body.gravitationalParameter())));
            if (impact != null) {
                panelLine(graphics, text("surface_time", duration(impact.seconds() - now)), 76, WHITE);
            } else if (showPeriapsis) {
                panelPair(graphics, altitudeText, period, 76);
            } else {
                panelLine(graphics, period, 76, WHITE);
            }
        }
        panelLine(graphics, target == null ? text("no_target") : text("target", target.label()), 88, TARGET);
        if (window != null) {
            panelLine(graphics, text("phase", degrees(window.currentPhase()), degrees(window.departurePhase())), 100, TARGET);
        } else if (phase != null) {
            panelLine(graphics, text("phase_only", degrees(phase)), 100, TARGET);
        }
        if (approach != null) {
            var label = "closest";
            if (!approach.contact() && target != null && target.body() != null && system.body(target.body()).orbit() != null
                    && approach.distance() < system.sphereOfInfluence(target.body())) {
                label = "encounter";
            }
            panelLine(graphics, text(label, distance(approach.distance()), number(approach.relativeSpeed(), 0)), 112, TARGET);
            panelLine(graphics, text(approach.contact() ? "surface_time" : "approach_time",
                    duration(approach.seconds() - now)), 124, MUTED);
        }

        if (elements == null) {
            return;
        }
        var armed = selected.maneuver().orElse(null);
        var node = armed == null ? draft : armed;
        if (node == null) {
            panelLine(graphics, window == null ? text("place_node")
                    : text("window", duration(window.node().seconds() - now)), 137, MUTED);
        } else {
            boolean burning = armed != null && node.seconds() < Math.max(now, elements.epochSeconds());
            var label = armed != null ? "armed" : node.seconds() < now ? "expired" : "node";
            var summary = burning ? text("burning", number(node.deltaV().length(), 2))
                    : text(label, duration(node.seconds() - now), number(node.deltaV().length(), 1));
            panelLine(graphics, summary, 137, PLAN);
            for (int i = 0; i < AXES.length; i++) {
                int y = AXIS_TOP + i * AXIS_HEIGHT;
                if (armed == null) {
                    graphics.fill(panelLeft + 5, y, panelLeft + panelWidth - 5, y + AXIS_HEIGHT - 1,
                            draggingAxis == i ? 0xff4b412f : 0xff293449);
                }
                double deltaV = node.deltaV().get(AXES[i]);
                panelLine(graphics, text(AXIS_NAMES[i], String.format(Locale.ROOT, "%+.1f", deltaV)), y + 2, WHITE);
            }
        }
        var budget = burnEstimate(selected, node);
        var propulsion = selected.propulsion().orElse(null);
        if (propulsion != null && propulsion.thrustCancels()) {
            panelLine(graphics, text("result.no_thrust"), 186, PLAN);
        } else if (!live && node != null && node.deltaV().lengthSqr() > 0) {
            double deltaV = node.deltaV().length();
            if (budget != null && budget.supplies(deltaV)) {
                panelLine(graphics, text("burn", number(budget.seconds(), 2), number(budget.fuel(), 1),
                        energy(budget.electric())), 186, PLAN);
            } else if (propulsion != null && propulsion.electricityLimits(deltaV)) {
                panelLine(graphics, text("result.insufficient_electricity"), 186, PLAN);
            } else {
                panelLine(graphics, text("result.insufficient_fuel"), 186, PLAN);
            }
        } else if (propulsion != null) {
            panelLine(graphics, text("propellant", number(propulsion.fuel(), 1), energy(propulsion.electric())),
                    186, MUTED);
        }
    }

    private void panelLine(GuiGraphics graphics, Component value, int y, int color) {
        drawText(graphics, value, panelLeft + 7, y, panelWidth - 14, color);
    }

    private static String energy(double joules) {
        if (joules >= 1_000_000) {
            return number(joules / 1_000_000, 1) + " MJ";
        }
        if (joules >= 1_000) {
            return number(joules / 1_000, 1) + " kJ";
        }
        return number(joules, 0) + " J";
    }

    private void panelPair(GuiGraphics graphics, Component first, Component second, int y) {
        int half = (panelWidth - 14) / 2;
        drawText(graphics, first, panelLeft + 7, y, half, WHITE);
        drawText(graphics, second, panelLeft + 7 + half, y, half, WHITE);
    }

    private void drawText(GuiGraphics graphics, Component value, int x, int y, int maxWidth, int color) {
        graphics.drawString(font, font.plainSubstrByWidth(value.getString(), maxWidth), x, y, color);
    }


    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (menu != null) {
            if (menu.isMouseOver(x, y)) {
                return menu.mouseClicked(x, y, button);
            }
            closeTargetMenu();
            return true;
        }
        if (inMap(x, y) && (button == 0 || button == 1)) {
            mapPress = button;
            dragged = false;
            rotating = button == 1 || scene.contactAt(x, y) == null && scene.markerAt(x, y) == null
                    && !Double.isFinite(orbitAt(x, y));
            return true;
        }
        if (button == 0 && draft != null && x >= panelLeft && x < panelLeft + panelWidth
                && y >= AXIS_TOP && y < AXIS_TOP + AXES.length * AXIS_HEIGHT) {
            draggingAxis = (int) (y - AXIS_TOP) / AXIS_HEIGHT;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    private boolean inMap(double x, double y) {
        return x >= mapBounds.left() && x < mapBounds.right() && y >= mapBounds.top() && y < mapBounds.bottom();
    }

    private double orbitAt(double x, double y) {
        double now = ClientOrbitalState.orbitSeconds(0);
        return scene.orbitAt(x, y, now + OrbitalPlanner.NODE_LEAD_SECONDS, now + ManeuverNode.MAX_LEAD_SECONDS);
    }

    private void clickMap(double x, double y) {
        var hit = scene.contactAt(x, y);
        if (hit != null && hasShiftDown()) {
            setTarget(hit.equals(target) ? null : hit);
            lastContact = null;
            return;
        }
        if (hit != null && hit.ship() != null) {
            shipPicked = true;
            selectShip(hit.ship());
            refresh(true);
        } else {
            var mark = scene.markerAt(x, y);
            if (mark != null) {
                if (mark.equals(MarkerKey.NODE)) {
                    nodeSelected = !nodeSelected;
                } else {
                    selectedMarker = mark.equals(selectedMarker) ? null : mark;
                }
                lastContact = null;
                return;
            }
            var selected = selectedView();
            if (selected != null && selected.maneuver().isEmpty()) {
                double seconds = orbitAt(x, y);
                if (Double.isFinite(seconds)) {
                    setDraft(new ManeuverNode(seconds, draft == null ? Vec3.ZERO : draft.deltaV()));
                    lastContact = null;
                    return;
                }
            }
        }
        long clickMillis = System.nanoTime() / 1_000_000;
        if (hit != null && hit.equals(lastContact) && clickMillis - lastContactMillis <= DOUBLE_CLICK_MS) {
            scene.focus(hit);
            lastContact = null;
        } else {
            lastContact = hit;
            lastContactMillis = clickMillis;
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (menu != null) {
            return menu.mouseDragged(x, y, button, dx, dy);
        }
        if (mapPress == button) {
            dragged = true;
            if (rotating) {
                scene.rotate(dx, dy);
            }
            return true;
        }
        if (button == 0 && draggingAxis >= 0 && draft != null) {
            var axis = AXES[draggingAxis];
            double sensitivity = hasShiftDown() ? 0.1 : hasControlDown() ? 10 : 2;
            double value = Math.clamp(draft.deltaV().get(axis) + dx * sensitivity,
                    -ManeuverNode.MAX_COMPONENT, ManeuverNode.MAX_COMPONENT);
            setDraft(new ManeuverNode(draft.seconds(), draft.deltaV().with(axis, value)));
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (menu != null) {
            return menu.mouseReleased(x, y, button);
        }
        if (mapPress == button) {
            mapPress = -1;
            if (button == 0 && !dragged && inMap(x, y)) {
                clickMap(x, y);
            }
            return true;
        }
        if (button == 0 && draggingAxis >= 0) {
            draggingAxis = -1;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (menu != null) {
            return menu.mouseScrolled(x, y, horizontal, vertical);
        }
        if (inMap(x, y)) {
            scene.zoom(vertical);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (OrbitalMapClient.isMapKey(key, scanCode)) {
            onClose();
            return true;
        }
        if (menu != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                closeTargetMenu();
                return true;
            }
            if (menu.keyPressed(key, scanCode, modifiers)) {
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void focusBody() {
        var selected = selectedView();
        ResourceLocation body = target != null && target.body() != null ? target.body()
                : selected == null ? OrbitalSystem.MOTHER_PLANET : selected.center();
        scene.focus(new Contact(body, null));
    }

    private void cycleShip() {
        var ids = sortedShips();
        if (!ids.isEmpty()) {
            shipPicked = true;
            selectShip(ids.get((ids.indexOf(selectedShip) + 1) % ids.size()));
            refresh(true);
        }
    }

    private void openTargetMenu() {
        var choices = new ArrayList<Contact>();
        choices.add(null);
        for (CelestialBody body : ClientOrbitalState.system().bodies()) {
            choices.add(new Contact(body.id(), null));
        }
        for (UUID id : sortedShips()) {
            if (!id.equals(selectedShip)) {
                choices.add(new Contact(null, id));
            }
        }
        menu = addRenderableWidget(new TargetMenu(choices));
        setFocused(menu);
    }

    private void closeTargetMenu() {
        if (menu != null) {
            removeWidget(menu);
            menu = null;
            setFocused(targetButton);
        }
    }

    private void setTarget(@Nullable Contact hit) {
        if (hit == null || !selectedShipEquals(hit.ship())) {
            target = hit;
            selectedMarker = null;
            refresh(true);
        }
    }

    private void planTransfer() {
        if (window != null) {
            setDraft(window.node());
        }
    }

    private void selectShip(@Nullable UUID id) {
        if (Objects.equals(id, selectedShip)) {
            return;
        }
        selectedShip = id;
        if (target != null && selectedShipEquals(target.ship())) {
            target = null;
        }
        draft = null;
        feedback = null;
        nodeSelected = false;
        selectedMarker = null;
        awaitingServer = false;
        lastForecast = Double.NEGATIVE_INFINITY;
    }

    private boolean selectedShipEquals(@Nullable UUID id) {
        return id != null && id.equals(selectedShip);
    }

    private void setDraft(@Nullable ManeuverNode next) {
        draft = next;
        nodeSelected = next != null;
        selectedMarker = null;
        feedback = null;
        refresh(true);
    }

    private void send(Optional<ManeuverNode> node) {
        feedback = null;
        awaitingServer = true;
        OrbitalNetworking.sendManeuver(selectedShip, node);
        refresh(false);
    }

    void receiveResult(UUID id, ManeuverResult result) {
        if (selectedShipEquals(id)) {
            awaitingServer = false;
            feedback = result;
            refresh(false);
        }
    }

    @Nullable
    private OrbitalMapShip selectedView() {
        return ships.get(selectedShip);
    }

    @Nullable
    private static VacuumPropulsion.Burn burnEstimate(@Nullable OrbitalMapShip selected, @Nullable ManeuverNode node) {
        if (selected == null || node == null) {
            return null;
        }
        return selected.propulsion().filter(propulsion -> !propulsion.thrustCancels())
                .map(propulsion -> propulsion.estimate(node.deltaV().length())).orElse(null);
    }

    private List<UUID> sortedShips() {
        return ships.keySet().stream().sorted().toList();
    }

    static Component bodyName(ResourceLocation id) {
        return Component.translatableWithFallback("map.blockspaceprogram.body." + id.getPath(), id.toString());
    }

    static Component text(String key, Object... args) {
        return Component.translatable("map.blockspaceprogram." + key, args);
    }

    static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static String number(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    private static String degrees(double radians) {
        return number(Math.toDegrees(radians), 0) + "°";
    }

    static String distance(double meters) {
        if (!Double.isFinite(meters)) {
            return "∞";
        }
        return Math.abs(meters) < 1_000 ? number(meters, 0) + " m" : number(meters / 1_000, 1) + " km";
    }

    private static String altitude(double meters, boolean live) {
        return live && Double.isFinite(meters) ? Math.round(meters) + " m" : distance(meters);
    }

    static String duration(double seconds) {
        if (!Double.isFinite(seconds)) {
            return "∞";
        }
        long time = (long) Math.ceil(Math.max(0, seconds));
        return time >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", time / 3600, time / 60 % 60, time % 60)
                : String.format(Locale.ROOT, "%02d:%02d", time / 60, time % 60);
    }


    private final class TargetMenu extends ObjectSelectionList<TargetMenu.Choice> {
        private static final int ROW_HEIGHT = 17;

        TargetMenu(List<Contact> choices) {
            super(OrbitalMapScreen.this.minecraft, panelWidth - 12,
                    Math.min(ROW_HEIGHT * choices.size() + 8, OrbitalMapScreen.this.height - BUTTON_Y - BUTTON_HEIGHT - 8),
                    BUTTON_Y + BUTTON_HEIGHT, ROW_HEIGHT);
            setX(panelLeft + 6);
            centerListVertically = false;
            for (var contact : choices) {
                var choice = new Choice(contact);
                addEntry(choice);
                if (Objects.equals(contact, target)) {
                    setSelected(choice);
                    setFocused(choice);
                    ensureVisible(choice);
                }
            }
        }

        @Override
        public int getRowWidth() {
            return getWidth() - 14;
        }

        @Override
        protected int getScrollbarPosition() {
            return getRight() - 7;
        }

        @Override
        protected void renderListBackground(GuiGraphics graphics) {
            graphics.fill(getX(), getY(), getRight(), getBottom(), 0xff1b2b42);
            graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xff4a617b);
        }

        @Override
        protected void renderListSeparators(GuiGraphics graphics) {}

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
                var choice = getSelected();
                if (choice != null) {
                    choice.choose();
                    return true;
                }
            }
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
                var choice = nextEntry(key == GLFW.GLFW_KEY_UP ? ScreenDirection.UP : ScreenDirection.DOWN);
                if (choice != null) {
                    setSelected(choice);
                    setFocused(choice);
                    ensureVisible(choice);
                }
                return true;
            }
            return super.keyPressed(key, scanCode, modifiers);
        }

        private final class Choice extends ObjectSelectionList.Entry<Choice> {
            @Nullable private final Contact contact;
            private final Component label;

            Choice(@Nullable Contact contact) {
                this.contact = contact;
                label = contact == null ? text("no_target") : contact.label();
            }

            void choose() {
                setTarget(contact);
                closeTargetMenu();
            }

            @Override
            public Component getNarration() {
                return label;
            }

            @Override
            public boolean mouseClicked(double x, double y, int button) {
                if (button != 0) {
                    return false;
                }
                choose();
                return true;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                if (hovered) {
                    graphics.fill(left, top, left + width, top + height, 0xff3b4f69);
                }
                drawText(graphics, label, left + 3, top + 3, width - 6, WHITE);
            }
        }
    }
}
