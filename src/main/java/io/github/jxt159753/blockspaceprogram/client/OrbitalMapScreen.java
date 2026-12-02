package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.NODE;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.SHIP;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.TARGET;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Contact;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Handle;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.ManeuverHit;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.MarkerKey;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverBudget;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalFlightControl.WarpResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalShipView;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalTimeWarp;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class OrbitalMapScreen extends Screen {
    private static final int WHITE = 0xffe6f0ff;
    private static final int MUTED = 0xff9fb4cc;
    private static final int PLAN = NODE;
    private static final int RED = 0xffff877e;
    private static final int AXIS_HEIGHT = 14;
    private static final Direction.Axis[] AXES = Direction.Axis.values();
    private static final String[] AXIS_NAMES = { "prograde", "normal", "radial" };
    private static final int MAP_LEFT = 8;
    private static final int BUTTON_Y = 31;
    private static final int BUTTON_HEIGHT = 17;
    private static final int JUMP_Y = BUTTON_Y + BUTTON_HEIGHT + 3;
    private static final int MAP_TOP = JUMP_Y + BUTTON_HEIGHT + 3;
    private static final long DOUBLE_CLICK_MS = 350;
    private static final double PAN_DRAG_THRESHOLD = 3;
    private static final int MAX_NODES = 8;
    private static final double MIN_NODE_GAP = 1;
    private static final Pattern DECIMAL = Pattern.compile("[+-]?[0-9]*(?:[.,][0-9]*)?");

    private final OrbitalMapScene scene = new OrbitalMapScene();
    private final Map<UUID, OrbitalMapShip> ships = new HashMap<>();
    private final EditBox[] fields = new EditBox[AXES.length];
    private Map<UUID, OrbitalShipView> lastShips = Map.of();
    @Nullable private OrbitalMapShip lastLiveShip;
    @Nullable private OrbitalSystem lastSystem;
    private double lastForecast = Double.NEGATIVE_INFINITY;
    private Rect mapBounds;
    private int panelLeft;
    private int panelWidth;
    private int panelRow;
    private int nodeTop;
    private Button shipButton;
    private Button targetButton;
    private Button focusShipButton;
    private Button hohmannButton;
    private Button clearButton;
    private Button previousNode;
    private Button nextNode;
    private Button executeButton;
    private Button cancelButton;
    private Button jumpNodeButton;
    private Button jumpApoapsisButton;
    private Button jumpPeriapsisButton;
    @Nullable private CompletableFuture<WarpResult> jumpCheck;
    private WarpResult jumpStatus = WarpResult.NOT_IN_ORBIT;
    @Nullable private TargetMenu menu;
    @Nullable private UUID selectedShip;
    @Nullable private Contact target;
    @Nullable private Burn draft;
    @Nullable private Burn armed;
    @Nullable private Burn selectedBurn;
    @Nullable private ManeuverPlan livePlan;
    private List<Burn> burns = List.of();
    @Nullable private VacuumPropulsion propulsion;
    @Nullable private ManeuverBudget budget;
    @Nullable private FuelTransferNetworking.Snapshot fuel;
    private int fuelRequestDelay;
    private int liveStage = -1;
    @Nullable private OrbitalMapForecast<ResourceLocation> forecast;
    @Nullable private OrbitalMapForecast<ResourceLocation> targetForecast;
    @Nullable private Approach approach;
    @Nullable private OrbitalPlanner.TransferWindow window;
    @Nullable private Double phase;
    @Nullable private ManeuverResult feedback;
    @Nullable private Object lastMapClick;
    @Nullable private MarkerKey selectedMarker;
    private long lastMapClickMillis;
    private boolean updatingFields;
    private boolean awaitingServer;
    private boolean shipPicked;
    private int mapPress = -1;
    private boolean rotating;
    private boolean dragged;
    @Nullable private PanPress panPress;
    @Nullable private ManeuverHit pressedManeuver;
    @Nullable private Handle draggingHandle;
    @Nullable private Track<ResourceLocation> dragPath;

    OrbitalMapScreen() {
        super(text("title"));
    }

    @Override
    protected void init() {
        boolean first = mapBounds == null;
        clearMapPress();
        lastMapClick = null;
        menu = null;
        panelWidth = Math.clamp(width / 3, 139, 210);
        panelLeft = width - panelWidth - 8;
        panelRow = height < 255 ? 10 : 12;
        nodeTop = 50 + 7 * panelRow;
        mapBounds = new Rect(MAP_LEFT, MAP_TOP, panelLeft - 6, height - 31);
        shipButton = addButton("ship_button", 0, BUTTON_Y, this::cycleShip);
        targetButton = addButton("target_button", 1, BUTTON_Y, this::openTargetMenu);
        hohmannButton = addButton("hohmann_button", 0, nodeTop + 102, this::planTransfer);
        hohmannButton.setTooltip(Tooltip.create(text("hohmann_tip")));
        int clearWidth = Math.min(68, panelWidth - 85);
        clearButton = addRenderableWidget(Button.builder(text("clear_button"), button -> changeNode(selectedBurn, null))
                .bounds(panelLeft + panelWidth - clearWidth - 6, nodeTop, clearWidth, 16).build());
        previousNode = addNodeButton("‹", "previous_node", 6, -1);
        nextNode = addNodeButton("›", "next_node", 62, 1);
        executeButton = addButton("execute_button", 1, nodeTop + 102, () -> send(Optional.ofNullable(draft)));
        cancelButton = addButton("cancel_button", 1, nodeTop + 102, () -> send(Optional.empty()));
        for (int axis = 0; axis < fields.length; axis++) {
            int left = panelLeft + panelWidth / 2;
            var field = new EditBox(font, left, axisY(axis), panelLeft + panelWidth - 33 - left, 13, text(AXIS_NAMES[axis]));
            field.setMaxLength(24);
            field.setFilter(value -> DECIMAL.matcher(value).matches());
            field.setTextColorUneditable(MUTED);
            final int index = axis;
            field.setResponder(value -> editComponent(index, value));
            fields[axis] = addRenderableWidget(field);
        }
        addMapButton("overview", 0, BUTTON_Y, () -> scene.focus(null));
        focusShipButton = addMapButton("focus_ship", 1, BUTTON_Y, () -> scene.focus(new Contact(null, selectedShip)));
        addMapButton("focus_body", 2, BUTTON_Y, this::focusBody);
        jumpNodeButton = addMapButton("warp_node", 0, JUMP_Y, () -> jumpTo(nodeJumpSeconds()));
        jumpApoapsisButton = addMapButton("warp_apoapsis", 1, JUMP_Y,
                () -> jumpTo(apsisJumpSeconds(Kind.APOAPSIS, ClientOrbitalState.orbitSeconds(0))));
        jumpPeriapsisButton = addMapButton("warp_periapsis", 2, JUMP_Y,
                () -> jumpTo(apsisJumpSeconds(Kind.PERIAPSIS, ClientOrbitalState.orbitSeconds(0))));
        refresh(true);
        if (first) {
            focusBody();
        }
    }

    private Button addNodeButton(String label, String tooltip, int offset, int step) {
        return addRenderableWidget(Button.builder(Component.literal(label), button -> cycleNode(step))
                .tooltip(Tooltip.create(text(tooltip))).bounds(panelLeft + offset, nodeTop, 16, 16).build());
    }

    private int axisY(int axis) {
        return nodeTop + 18 + axis * AXIS_HEIGHT;
    }

    private Button addButton(String label, int column, int y, Runnable action) {
        int buttonWidth = (panelWidth - 15) / 2;
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(panelLeft + 6 + column * (buttonWidth + 3), y, buttonWidth, BUTTON_HEIGHT).build());
    }

    private Button addMapButton(String label, int column, int y, Runnable action) {
        int buttonWidth = (mapBounds.right() - mapBounds.left() - 6) / 3;
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(MAP_LEFT + column * (buttonWidth + 3), y, buttonWidth, BUTTON_HEIGHT).build());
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
        if (fuelRequestDelay > 0) {
            fuelRequestDelay--;
        }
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
        armed = selected == null ? null : OrbitalMapOrbits.maneuver(selected.maneuver().orElse(null));
        if (armed != null) {
            draft = null;
        }
        double now = ClientOrbitalState.orbitSeconds(0);
        livePlan = selected != null && selected.isLive() ? ClientOrbitalState.maneuverPlan(selectedShip) : null;
        var single = armed == null ? draft : armed;
        burns = livePlan != null ? livePlan.burns() : single == null ? List.of() : List.of(single);
        if (selectedBurn == null || !burns.contains(selectedBurn)) {
            selectedBurn = burns.stream().filter(burn -> burn.seconds() >= now).findFirst()
                    .orElse(burns.isEmpty() ? null : burns.getFirst());
        }
        boolean expiredSinceForecast = burns.stream().anyMatch(burn -> burn.seconds() >= lastForecast && burn.seconds() < now);
        if (changed || shipsChanged || lastSystem != system || now < lastForecast || now >= lastForecast + 1 || expiredSinceForecast) {
            lastSystem = system;
            lastForecast = now;
            updateForecast(system, selected, now);
            updateBudget(selected, now);
        }
        shipButton.active = ships.size() > 1 || selected == null && !ships.isEmpty();
        targetButton.active = true;
        focusShipButton.active = selected != null;
        hohmannButton.active = armed == null && window != null
                && window.node().seconds() <= now + ManeuverNode.MAX_LEAD_SECONDS && window.node().valid()
                && canAdd(window.node().seconds());
        clearButton.visible = previousNode.visible = nextNode.visible = selectedBurn != null;
        clearButton.active = armed == null && selectedBurn != null;
        int index = selectedBurn == null ? -1 : burns.indexOf(selectedBurn);
        previousNode.active = index > 0;
        nextNode.active = index >= 0 && index < burns.size() - 1;
        executeButton.visible = selected != null && livePlan == null && armed == null;
        executeButton.active = executeButton.visible && !awaitingServer && draft != null && draft.seconds() > now
                && forecast != null && forecast.preview() != null && !forecast.preview().legs().isEmpty()
                && budget != null && budget.supplied() && budget.seconds() > 0 && !propulsion.thrustCancels();
        cancelButton.visible = armed != null;
        cancelButton.active = cancelButton.visible && !awaitingServer;
        refreshJumpButtons(selected, now);
        refreshFields(now);
    }

    private void refreshJumpButtons(@Nullable OrbitalMapShip selected, double now) {
        var server = minecraft.getSingleplayerServer();
        if (server == null || server.isPublished()) {
            jumpCheck = null;
            jumpStatus = WarpResult.MULTIPLAYER;
        } else if (minecraft.player != null && (jumpCheck == null || jumpCheck.isDone())) {
            if (jumpCheck != null) {
                jumpStatus = jumpCheck.getNow(WarpResult.NOT_IN_ORBIT);
            }
            var pilot = minecraft.player.getUUID();
            jumpCheck = server.submit(() -> OrbitalTimeWarp.jumpAvailability(server, pilot));
        }
        String blocked = switch (jumpStatus) {
            case MULTIPLAYER -> "warp_multiplayer";
            case NOT_COASTING -> "warp_coast";
            case BUSY -> "warp_busy";
            case STARTED -> selected != null && selected.isLive() ? null : "warp_select_live";
            default -> "warp_in_orbit";
        };
        updateJumpButton(jumpNodeButton, nodeJumpSeconds(), now, blocked, "warp_node_tip", "warp_no_node");
        updateJumpButton(jumpApoapsisButton, apsisJumpSeconds(Kind.APOAPSIS, now), now, blocked,
                "warp_apoapsis_tip", "warp_no_apsis");
        updateJumpButton(jumpPeriapsisButton, apsisJumpSeconds(Kind.PERIAPSIS, now), now, blocked,
                "warp_periapsis_tip", "warp_no_apsis");
    }

    private static void updateJumpButton(Button button, double seconds, double now, @Nullable String blocked,
                                         String tip, String missing) {
        String disabled = blocked != null ? blocked : !Double.isFinite(seconds) ? missing
                : seconds <= now ? "warp_too_close" : null;
        button.active = disabled == null;
        button.setTooltip(Tooltip.create(text(disabled == null ? tip : disabled)));
    }

    private double nodeJumpSeconds() {
        return selectedBurn != null && budget != null && budget.seconds() > 0 && hasPlacement(selectedBurn)
                ? budget.ignitionSeconds(selectedBurn) - 30 : Double.NaN;
    }

    private double apsisJumpSeconds(Kind kind, double now) {
        return forecast == null ? Double.NaN : forecast.coast().markers().stream()
                .filter(marker -> marker.kind() == kind && marker.seconds() >= now)
                .mapToDouble(marker -> marker.seconds() - 10).min().orElse(Double.NaN);
    }

    private void jumpTo(double seconds) {
        if (minecraft.player != null && Double.isFinite(seconds) && seconds > ClientOrbitalState.orbitSeconds(0)) {
            // Brigadier's double reader accepts decimal notation.
            minecraft.player.connection.sendCommand("bsp_warp to " + BigDecimal.valueOf(seconds).toPlainString());
        }
    }

    private void updateBudget(@Nullable OrbitalMapShip selected, double now) {
        liveStage = -1;
        propulsion = selected == null ? null : selected.propulsion().orElse(null);
        budget = null;
        if (selected == null || selectedBurn == null || isExpired(selectedBurn, now)) {
            return;
        }
        if (selected.isLive()) {
            var ship = liveEntity(selected);
            if (ship != null) {
                if (fuelRequestDelay == 0 && minecraft.player != null && minecraft.player.getVehicle() == ship) {
                    FuelTransferClient.requestReading(ship);
                    fuelRequestDelay = 20;
                }
                liveStage = ship.activeStage();
                var reading = fuel != null && fuel.shipId() == ship.getId() ? fuel.reading() : null;
                propulsion = OrbitalShipPropulsion.estimateLive(ship, reading);
            }
        }
        if (propulsion != null) {
            budget = ManeuverBudget.estimate(propulsion, burns, selectedBurn, now);
        }
    }

    private void updateForecast(OrbitalSystem system, @Nullable OrbitalMapShip selected, double now) {
        CelestialBody targetBody = target == null || target.body() == null ? null : system.findBody(target.body());
        var targetShip = target == null ? null : ships.get(target.ship());
        var selectedOrbit = selected == null ? null : selected.orbit();
        var targetOrbit = targetBody != null ? targetBody.orbit() : targetShip == null ? null : targetShip.orbit();
        var current = selectedOrbit == null ? null : new OrbitalMapOrbits(system, selectedOrbit);
        var destination = targetOrbit == null ? null : new OrbitalMapOrbits(system, targetOrbit);
        var reference = destination == null ? OrbitVector.NORTH : destination.normal();
        forecast = current == null ? null : OrbitalMapForecast.calculatePlan(current, selected.isLive(), burns, reference, now);
        if (livePlan != null && forecast != null) {
            livePlan.rememberPositions(forecast);
        }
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
        var data = new OrbitalMapScene.Data(selectedShip, target, forecast, targetForecast, approach, burns, selectedBurn,
                livePlan, armed != null, dragPath, selectedMarker);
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
        int line = 52;
        panelLine(graphics, text("selected", shortId(selectedShip), bodyName(body.id())), 52, SHIP);
        if (elements == null) {
            panelLine(graphics, text(selected.status() == OrbitalMapShip.FlightStatus.LANDED ? "landed" : "vertical_flight"),
                    line + panelRow, WHITE);
            panelLine(graphics, altitudeText, line + 2 * panelRow, WHITE);
        } else {
            double periapsis = elements.periapsis() - body.radius();
            boolean showPeriapsis = !live || periapsis >= 0;
            panelPair(graphics, showPeriapsis ? text("periapsis", altitude(periapsis, live)) : altitudeText,
                    text("apoapsis", altitude(elements.apoapsis() - body.radius(), live)), line + panelRow);
            var impact = forecast == null ? null : forecast.coast().impact();
            var period = text("period", duration(elements.period(body.gravitationalParameter())));
            if (impact != null) {
                panelLine(graphics, text("surface_time", duration(impact.seconds() - now)), line + 2 * panelRow, WHITE);
            } else if (showPeriapsis) {
                panelPair(graphics, altitudeText, period, line + 2 * panelRow);
            } else {
                panelLine(graphics, period, line + 2 * panelRow, WHITE);
            }
        }
        panelLine(graphics, target == null ? text("no_target") : text("target", target.label()), line + 3 * panelRow, TARGET);
        if (window != null) {
            panelLine(graphics, text("phase", degrees(window.currentPhase()), degrees(window.departurePhase())),
                    line + 4 * panelRow, TARGET);
        } else if (phase != null) {
            panelLine(graphics, text("phase_only", degrees(phase)), line + 4 * panelRow, TARGET);
        }
        if (approach != null) {
            var label = "closest";
            if (!approach.contact() && target != null && target.body() != null && system.body(target.body()).orbit() != null
                    && approach.distance() < system.sphereOfInfluence(target.body())) {
                label = "encounter";
            }
            panelLine(graphics, text(label, distance(approach.distance()), number(approach.relativeSpeed(), 0)),
                    line + 5 * panelRow, TARGET);
            panelLine(graphics, text(approach.contact() ? "surface_time" : "approach_time",
                    duration(approach.seconds() - now)), line + 6 * panelRow, MUTED);
        }

        if (selectedBurn == null) {
            if (elements != null) {
                panelLine(graphics, window == null ? text("place_node")
                        : text("window", duration(window.node().seconds() - now)), nodeTop + 6, MUTED);
            }
            if (propulsion != null && !live) {
                panelLine(graphics, text("propellant", number(propulsion.fuel(), 1), energy(propulsion.electric())),
                        nodeTop + 22, MUTED);
            }
            return;
        }
        var node = selectedBurn;
        boolean expired = isExpired(node, now);
        int color = expired ? OrbitalMapScene.EXPIRED : PLAN;
        graphics.drawCenteredString(font, text("node_count", burns.indexOf(node) + 1, burns.size()), panelLeft + 42,
                nodeTop + 4, color);
        for (int axis = 0; axis < AXES.length; axis++) {
            int y = axisY(axis) + 2;
            panelLine(graphics, text(AXIS_NAMES[axis]), y, expired ? color : OrbitalMapScene.axisColor(axis));
            graphics.drawString(font, text("delta_v_unit"), panelLeft + panelWidth - 29, y, MUTED);
        }
        var amount = number(node.deltaV().length(), 2);
        boolean burning = armed != null && elements != null && node.seconds() < Math.max(now, elements.epochSeconds());
        var summary = expired ? text("expired_delta_v", amount) : burning ? text("burning", amount)
                : text(armed == null ? "node" : "armed", duration(node.seconds() - now), amount);
        panelLine(graphics, summary, nodeTop + 62, color);
        if (expired || !burning && !hasPlacement(node)) {
            if (!expired) {
                panelLine(graphics, text("node_unreachable"), nodeTop + 74, MUTED);
            }
            return;
        }
        if (budget == null) {
            panelLine(graphics, text("no_propulsion_estimate"), nodeTop + 74, MUTED);
            return;
        }
        if (!live && propulsion.thrustCancels()) {
            panelLine(graphics, text("result.no_thrust"), nodeTop + 74, RED);
            return;
        }
        boolean supplied = budget.supplied();
        var burn = live ? text(supplied ? "burn_time" : "burn_until_empty", number(budget.seconds(), 2))
                : text("burn", number(budget.seconds(), 2), number(budget.fuel(), 1), energy(budget.electric()));
        panelLine(graphics, burn, nodeTop + 74, supplied ? WHITE : RED);
        if (live) {
            var remaining = number(Math.abs(budget.remainingDeltaV()), 2);
            var label = supplied ? liveStage < 0 ? text("stage_remaining", remaining)
                    : text("stage_number_remaining", liveStage + 1, remaining)
                    : text("stage_shortfall", remaining);
            panelLine(graphics, label, nodeTop + 86, supplied ? SHIP : RED);
        } else if (!supplied) {
            var key = propulsion.electricityLimits(node.deltaV().length()) ? "result.insufficient_electricity"
                    : "result.insufficient_fuel";
            panelLine(graphics, text(key), nodeTop + 86, RED);
        }
    }

    private boolean hasPlacement(Burn burn) {
        return forecast != null && forecast.nodes().stream().anyMatch(node -> node.burn().equals(burn));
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
            lastMapClick = null;
            if (menu.isMouseOver(x, y)) {
                return menu.mouseClicked(x, y, button);
            }
            closeTargetMenu();
            return true;
        }
        if (inMap(x, y) && (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE)) {
            if (getFocused() instanceof EditBox) {
                setFocused(null);
                refreshFields(ClientOrbitalState.orbitSeconds(0));
            }
            clearMapPress();
            mapPress = button;
            dragged = false;
            if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE || button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hasShiftDown()) {
                var contact = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? scene.contactAt(x, y) : null;
                panPress = new PanPress(x, y, scene.panAnchor(x, y), contact);
                lastMapClick = null;
                return true;
            }
            var maneuver = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? scene.maneuverAt(x, y) : null;
            if (maneuver != null && burns.contains(maneuver.burn())) {
                pressedManeuver = maneuver;
                selectBurn(maneuver.burn());
                rotating = false;
                if (maneuver.handle() != null) {
                    lastMapClick = null;
                }
                if (canEdit(ClientOrbitalState.orbitSeconds(0))) {
                    draggingHandle = maneuver.handle();
                    if (draggingHandle == null) {
                        startMovingNode();
                    }
                }
                return true;
            }
            rotating = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || scene.contactAt(x, y) == null && scene.markerAt(x, y) == null
                    && !Double.isFinite(orbitAt(x, y));
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                lastMapClick = null;
            }
            return true;
        }
        lastMapClick = null;
        return super.mouseClicked(x, y, button);
    }

    private void clearMapPress() {
        if (panPress != null) {
            scene.releasePan();
            panPress = null;
        }
        mapPress = -1;
        pressedManeuver = null;
        dragPath = null;
        draggingHandle = null;
    }

    private boolean inMap(double x, double y) {
        return x >= mapBounds.left() && x < mapBounds.right() && y >= mapBounds.top() && y < mapBounds.bottom();
    }

    private double orbitAt(double x, double y) {
        double now = ClientOrbitalState.orbitSeconds(0);
        return scene.orbitAt(x, y, now + OrbitalPlanner.NODE_LEAD_SECONDS, now + ManeuverNode.MAX_LEAD_SECONDS, false);
    }

    private void clickMap(double x, double y) {
        var hit = scene.contactAt(x, y);
        if (hit != null && hasShiftDown()) {
            toggleTarget(hit);
            return;
        }
        if (hit != null && hit.ship() != null) {
            shipPicked = true;
            selectShip(hit.ship());
            refresh(true);
        } else {
            var mark = scene.markerAt(x, y);
            if (mark != null) {
                if (mapDoubleClick(mark)) {
                    selectedMarker = mark;
                    scene.centerOn(mark);
                } else {
                    selectedMarker = mark.equals(selectedMarker) ? null : mark;
                }
                return;
            }
            var selected = selectedView();
            if (selected != null && armed == null) {
                double seconds = orbitAt(x, y);
                if (Double.isFinite(seconds) && canAdd(seconds)) {
                    changeNode(null, new Burn(seconds, draft == null ? OrbitVector.ZERO : draft.deltaV()));
                    lastMapClick = null;
                    return;
                }
            }
        }
        if (mapDoubleClick(hit)) {
            scene.focus(hit);
        }
    }

    private void toggleTarget(Contact hit) {
        setTarget(hit.equals(target) ? null : hit);
        lastMapClick = null;
    }

    private boolean mapDoubleClick(@Nullable Object hit) {
        long now = System.nanoTime() / 1_000_000;
        boolean repeated = hit != null && hit.equals(lastMapClick) && now - lastMapClickMillis <= DOUBLE_CLICK_MS;
        lastMapClick = repeated ? null : hit;
        lastMapClickMillis = now;
        return repeated;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (menu != null) {
            return menu.mouseDragged(x, y, button, dx, dy);
        }
        if (mapPress == button) {
            if (panPress != null) {
                if (dragged || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE || panPress.beyondThreshold(x, y)) {
                    scene.pan(panPress.anchor(), x, y);
                    dragged = true;
                }
                return true;
            }
            dragged = true;
            lastMapClick = null;
            if (rotating) {
                scene.rotate(dx, dy);
            } else if (canEdit(ClientOrbitalState.orbitSeconds(0))) {
                if (draggingHandle != null) {
                    double sensitivity = hasShiftDown() ? 0.1 : hasControlDown() ? 10 : 2;
                    int axis = draggingHandle.axis();
                    double value = Math.clamp(component(selectedBurn, axis) + sensitivity * draggingHandle.motion(dx, dy),
                            -ManeuverNode.MAX_COMPONENT, ManeuverNode.MAX_COMPONENT);
                    changeComponent(axis, Math.round(value * 1000) / 1000.0);
                } else if (dragPath != null) {
                    moveNode(x, y);
                }
            }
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
            var press = panPress;
            var maneuver = pressedManeuver;
            clearMapPress();
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && !dragged && inMap(x, y)) {
                if (press != null) {
                    if (press.contact() != null && !press.beyondThreshold(x, y)) {
                        toggleTarget(press.contact());
                    }
                } else if (maneuver == null) {
                    clickMap(x, y);
                } else if (maneuver.handle() == null && burns.contains(maneuver.burn()) && mapDoubleClick(maneuver.burn())) {
                    scene.centerOn(maneuver.burn());
                }
            }
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private record PanPress(double x, double y, @Nullable OrbitVector anchor, @Nullable Contact contact) {
        boolean beyondThreshold(double mouseX, double mouseY) {
            return Math.hypot(mouseX - x, mouseY - y) > PAN_DRAG_THRESHOLD;
        }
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
        if (getFocused() instanceof EditBox && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            setFocused(null);
            refreshFields(ClientOrbitalState.orbitSeconds(0));
            return true;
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
            if (!Objects.equals(target, hit)) {
                scene.targetChanged();
            }
            target = hit;
            selectedMarker = null;
            refresh(true);
        }
    }

    private void planTransfer() {
        if (window != null) {
            changeNode(null, OrbitalMapOrbits.maneuver(window.node()));
        }
    }

    private void selectShip(@Nullable UUID id) {
        if (Objects.equals(id, selectedShip)) {
            return;
        }
        scene.stopCentering();
        selectedShip = id;
        if (target != null && selectedShipEquals(target.ship())) {
            target = null;
        }
        draft = null;
        burns = List.of();
        selectedBurn = null;
        fuel = null;
        fuelRequestDelay = 0;
        dragPath = null;
        draggingHandle = null;
        feedback = null;
        selectedMarker = null;
        awaitingServer = false;
        lastForecast = Double.NEGATIVE_INFINITY;
    }

    private boolean selectedShipEquals(@Nullable UUID id) {
        return id != null && id.equals(selectedShip);
    }

    private boolean canAdd(double seconds) {
        return livePlan == null || burns.size() < MAX_NODES
                && burns.stream().noneMatch(burn -> Math.abs(burn.seconds() - seconds) < MIN_NODE_GAP);
    }

    private void cycleNode(int step) {
        int index = burns.indexOf(selectedBurn) + step;
        selectBurn(burns.get(index));
    }

    private void selectBurn(Burn burn) {
        if (!burn.equals(selectedBurn)) {
            selectedBurn = burn;
            selectedMarker = null;
            refresh(true);
        }
    }

    private void changeNode(@Nullable Burn old, @Nullable Burn next) {
        if (Objects.equals(old, next)) {
            return;
        }
        if (old != null) {
            scene.replaceBurn(old, next);
        }
        selectedBurn = next;
        if (livePlan == null) {
            draft = next;
        } else {
            var updated = new ArrayList<>(burns);
            int index = old == null ? -1 : updated.indexOf(old);
            if (index >= 0) {
                updated.remove(index);
            }
            if (next != null) {
                updated.add(next);
            } else if (!updated.isEmpty()) {
                selectedBurn = updated.get(Math.min(index, updated.size() - 1));
            }
            livePlan.setBurns(updated);
            if (old != null && next == null) {
                ClientManeuver.nodeDeleted(selectedShip, old);
            }
        }
        selectedMarker = null;
        feedback = null;
        refresh(true);
    }

    private void startMovingNode() {
        var ship = selectedView();
        var conic = new OrbitalMapOrbits(ClientOrbitalState.system(), ship.orbit());
        var earlier = burns.subList(0, burns.indexOf(selectedBurn));
        var before = OrbitalMapForecast.calculatePlan(conic, ship.isLive(), earlier, null, ClientOrbitalState.orbitSeconds(0));
        dragPath = before.planned();
    }

    private void moveNode(double x, double y) {
        int index = burns.indexOf(selectedBurn);
        double now = ClientOrbitalState.orbitSeconds(0);
        double earliest = now + OrbitalPlanner.NODE_LEAD_SECONDS;
        double latest = now + ManeuverNode.MAX_LEAD_SECONDS;
        if (index > 0) {
            earliest = Math.max(earliest, burns.get(index - 1).seconds() + MIN_NODE_GAP);
        }
        if (index + 1 < burns.size()) {
            latest = Math.min(latest, burns.get(index + 1).seconds() - MIN_NODE_GAP);
        }
        double seconds = scene.orbitAt(x, y, earliest, latest, true);
        if (Double.isFinite(seconds)) {
            changeNode(selectedBurn, new Burn(seconds, selectedBurn.deltaV()));
        }
    }

    private boolean canEdit(double now) {
        var ship = selectedView();
        return armed == null && !awaitingServer && selectedBurn != null && !isExpired(selectedBurn, now)
                && ship != null && ship.orbit() != null;
    }

    private boolean isExpired(Burn burn, double now) {
        return armed == null && burn.seconds() < now;
    }

    private void refreshFields(double now) {
        updatingFields = true;
        boolean visible = selectedBurn != null && selectedView() != null;
        boolean editable = canEdit(now);
        for (int axis = 0; axis < fields.length; axis++) {
            var field = fields[axis];
            field.visible = visible;
            field.setEditable(editable);
            if (visible && (!field.isFocused() || !editable)) {
                String value = BigDecimal.valueOf(component(selectedBurn, axis)).stripTrailingZeros().toPlainString();
                if (!field.getValue().equals(value)) {
                    field.setValue(value);
                }
                field.setTextColor(WHITE);
            }
        }
        updatingFields = false;
    }

    private void editComponent(int axis, String input) {
        if (updatingFields || !canEdit(ClientOrbitalState.orbitSeconds(0))) {
            return;
        }
        double value;
        try {
            value = Double.parseDouble(input.replace(',', '.'));
        } catch (NumberFormatException ignored) {
            fields[axis].setTextColor(RED);
            return;
        }
        boolean valid = Math.abs(value) <= ManeuverNode.MAX_COMPONENT;
        fields[axis].setTextColor(valid ? WHITE : RED);
        if (valid) {
            changeComponent(axis, value);
        }
    }

    private static double component(Burn burn, int axis) {
        return OrbitalMapOrbits.minecraftVector(burn.deltaV()).get(AXES[axis]);
    }

    private void changeComponent(int axis, double value) {
        var deltaV = OrbitalMapOrbits.minecraftVector(selectedBurn.deltaV()).with(AXES[axis], value);
        changeNode(selectedBurn, new Burn(selectedBurn.seconds(), OrbitalMapOrbits.vector(deltaV)));
    }

    private void send(Optional<Burn> node) {
        feedback = null;
        awaitingServer = true;
        OrbitalNetworking.sendManeuver(selectedShip, node.map(OrbitalMapOrbits::node));
        refresh(false);
    }

    void receiveResult(UUID id, ManeuverResult result) {
        if (selectedShipEquals(id)) {
            awaitingServer = false;
            feedback = result;
            refresh(false);
        }
    }

    void receiveFuel(FuelTransferNetworking.Snapshot snapshot) {
        if (minecraft.player != null && minecraft.player.getVehicle() instanceof AssembledShipEntity ship
                && snapshot.shipId() == ship.getId() && selectedShipEquals(ship.getUUID())) {
            fuel = snapshot;
            updateBudget(selectedView(), ClientOrbitalState.orbitSeconds(0));
        }
    }

    @Nullable
    private OrbitalMapShip selectedView() {
        return ships.get(selectedShip);
    }

    @Nullable
    private AssembledShipEntity liveEntity(OrbitalMapShip selected) {
        var id = selected.sample().ship();
        if (minecraft.player != null && minecraft.player.getRootVehicle() instanceof AssembledShipEntity ship
                && id.equals(ship.getUUID())) {
            return ship;
        }
        if (minecraft.level != null) {
            for (var entity : minecraft.level.entitiesForRendering()) {
                if (entity instanceof AssembledShipEntity ship && id.equals(ship.getUUID())) {
                    return ship;
                }
            }
        }
        return null;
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
