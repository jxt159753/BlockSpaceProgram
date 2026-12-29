package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapDrag.MIN_NODE_GAP;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.NODE;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.SHIP;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.TARGET;
import static io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.predictedNode;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Contact;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.Handle;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.ManeuverHit;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapScene.MarkerKey;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverBudget;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalFlightControl.WarpResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Approach;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Kind;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Track;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapJump;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking.RegionContacts;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalPlanner;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalShipView;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalTimeWarp;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalTimeWarp.Controls;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession.Status;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoublePredicate;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class OrbitalMapScreen extends Screen {
    private static final int WHITE = 0xffe6f0ff;
    private static final int MUTED = 0xff9fb4cc;
    private static final int BORDER = 0xff2b455e;
    private static final int PANEL = 0xff0e1c2b;
    private static final int HOVER = 0xff203e56;
    private static final int PLAN = NODE;
    private static final int RED = 0xffff877e;
    private static final int FIELD_HEIGHT = 13;
    private static final int PANEL_PADDING = 7;
    private static final int PANEL_GAP = 5;
    private static final int MENU_Z = 500;
    private static final Direction.Axis[] AXES = Direction.Axis.values();
    private static final String[] AXIS_NAMES = { "prograde", "normal", "radial" };
    private static final int MAP_LEFT = 8;
    private static final int BUTTON_Y = 29;
    private static final int BUTTON_HEIGHT = 17;
    private static final int MAP_TOP = BUTTON_Y + BUTTON_HEIGHT + PANEL_GAP;
    private static final int PANEL_TOP = MAP_TOP;
    private static final int PANEL_BODY_TOP = PANEL_TOP + BUTTON_HEIGHT + PANEL_GAP;
    private static final List<String> JUMPS = List.of("warp_node", "warp_apoapsis", "warp_periapsis", "warp_soi", "warp_closest");
    private static final List<Kind> LEGEND = List.of(Kind.APOAPSIS, Kind.PERIAPSIS, Kind.ASCENDING, Kind.DESCENDING,
            Kind.ENTRY, Kind.IMPACT);
    private static final long DOUBLE_CLICK_MS = 350;
    private static final double PAN_DRAG_THRESHOLD = 3;
    private static final int MAX_NODES = 8;
    private static final Pattern DECIMAL = Pattern.compile("[+-]?[0-9]*(?:[.,][0-9]*)?");

    private final OrbitalMapScene scene = new OrbitalMapScene();
    private final Map<UUID, OrbitalMapShip> ships = new HashMap<>();
    private ShipNames.Labels shipNames = new ShipNames.Labels(Map.of());
    private final Set<UUID> contactOnly = new HashSet<>();
    private final NodeRow[] nodeRows = new NodeRow[MAX_NODES];
    private final Button[] nodeAutomatic = new Button[MAX_NODES];
    private final EditBox[] fields = new EditBox[AXES.length];
    private Map<UUID, OrbitalShipView> lastShips = Map.of();
    @Nullable private OrbitalMapShip lastLiveShip;
    @Nullable private RegionContacts lastContacts;
    @Nullable private OrbitalSystem lastSystem;
    @Nullable private ClientLevel lastLevel;
    private double lastForecast = Double.NEGATIVE_INFINITY;
    private Rect mapBounds;
    private int panelLeft;
    private int panelWidth;
    private int panelScroll;
    private boolean panelScrolling;
    @Nullable private PanelLayout panelLayout;
    private Button shipButton;
    private Button targetButton;
    private Button focusShipButton;
    private Button matchPlaneButton;
    private Button hohmannButton;
    private Button clearButton;
    private Button previousNode;
    private Button nextNode;
    private EditBox altitudeField;
    private Button setAltitudeButton;
    private Button circularizeButton;
    private Button executeButton;
    private Button cancelButton;
    private Button removeShipButton;
    private Button renameShipButton;
    private Button remoteControlButton;
    private Status remoteControlStatus = Status.HIDDEN;
    private int remoteQueryDelay;
    private Button automaticButton;
    private Button jumpNodeButton;
    private Button jumpApoapsisButton;
    private Button jumpPeriapsisButton;
    private Button jumpSoiButton;
    private Button jumpClosestButton;
    private Button slowerButton;
    private Button fasterButton;
    private Button stopButton;
    @Nullable private CompletableFuture<Controls> warpCheck;
    @Nullable private Controls warpControls;
    @Nullable private TargetMenu menu;
    @Nullable private UUID selectedShip;
    @Nullable private OrbitalMapScene.LandingImpact landing;
    @Nullable private Contact target;
    @Nullable private Contact systemTarget;
    @Nullable private Burn draft;
    @Nullable private Burn armed;
    @Nullable private Burn selectedBurn;
    @Nullable private ManeuverPlan livePlan;
    private List<Burn> burns = List.of();
    @Nullable private VacuumPropulsion propulsion;
    @Nullable private ManeuverBudget budget;
    private ManeuverThrottle.Plan estimatedExecution = ManeuverThrottle.Plan.MAIN_ENGINE;
    private int liveStage = -1;
    @Nullable private OrbitalMapForecast<ResourceLocation> forecast;
    @Nullable private OrbitalMapForecast<ResourceLocation> targetForecast;
    private OrbitVector referenceNormal = OrbitVector.NORTH;
    @Nullable private Approach approach;
    @Nullable private Approach coastApproach;
    @Nullable private ManeuverNode planeChange;
    @Nullable private OrbitalPlanner.TransferWindow window;
    @Nullable private Double phase;
    private double relativeInclination;
    @Nullable private Component planeBlocked;
    @Nullable private Component transferBlocked;
    @Nullable private Component altitudeFeedback;
    @Nullable private ManeuverResult feedback;
    @Nullable private Component removalFeedback;
    @Nullable private Component renameFeedback;
    private long removalConfirmationUntil = Long.MIN_VALUE;
    private boolean awaitingRemoval;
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
    @Nullable private OrbitalMapDrag<ResourceLocation> dragPath;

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
        panelScrolling = false;
        int mapRight = panelLeft - 7;
        int jumpWidth = JUMPS.stream().mapToInt(key -> font.width(text(key))).max().orElseThrow() + 8;
        boolean singleRow = mapRight - MAP_LEFT >= JUMPS.size() * (jumpWidth + 3) - 3;
        int lastRow = height - 8 - BUTTON_HEIGHT;
        int jumpY = singleRow ? lastRow : lastRow - BUTTON_HEIGHT - 3;
        mapBounds = new Rect(MAP_LEFT, MAP_TOP, mapRight, jumpY - PANEL_GAP);
        shipButton = addRenderableWidget(Button.builder(text("ship_button"), button -> cycleShip())
                .bounds(panelLeft + panelWidth - 88, PANEL_TOP + 2, 62, BUTTON_HEIGHT).build(MapButton::new));
        addRenderableWidget(Button.builder(text("help_button"), button -> {})
                .bounds(panelLeft + panelWidth - 22, PANEL_TOP + 2, 16, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.empty().append(text("map_controls")).append("\n")
                        .append(text("view_controls")).append("\n").append(text("node_controls"))))
                .build(MapButton::new));
        int targetWidth = Math.max(66, font.width(text("target_button")) + 6);
        targetButton = addWidget(Button.builder(text("target_button"), button -> openTargetMenu())
                .bounds(panelLeft + panelWidth - targetWidth - PANEL_PADDING, 0, targetWidth, BUTTON_HEIGHT).build(MapButton::new));
        int clearWidth = Math.max(44, font.width(text("clear_button")) + 8);
        int clearLeft = panelWidth - clearWidth - PANEL_PADDING;
        previousNode = addNodeButton("previous_node_button", "previous_node", clearLeft - 38, -1);
        nextNode = addNodeButton("next_node_button", "next_node", clearLeft - 19, 1);
        clearButton = addWidget(Button.builder(text("clear_button"), button -> changeNode(selectedBurn, null))
                .bounds(panelLeft + clearLeft, 0, clearWidth, BUTTON_HEIGHT).build(MapButton::new));
        for (int index = 0; index < nodeRows.length; index++) {
            nodeRows[index] = addWidget(new NodeRow(index));
            int row = index;
            nodeAutomatic[index] = addAutomaticButton(() -> toggleAutomatic(burns.get(row)));
        }
        automaticButton = addAutomaticButton(() -> toggleAutomatic(selectedBurn));
        for (int axis = 0; axis < fields.length; axis++) {
            var field = addDecimalField(AXIS_NAMES[axis], "delta_v_unit");
            final int index = axis;
            field.setResponder(value -> editComponent(index, value));
            fields[axis] = field;
        }
        String altitude = altitudeField == null ? "" : altitudeField.getValue();
        altitudeField = addDecimalField("target_altitude", "altitude_unit");
        altitudeField.setValue(altitude);
        altitudeField.setResponder(value -> altitudeFeedback = null);
        setAltitudeButton = addPanelButton("set_altitude_button", 0, () -> planAltitude(false));
        setAltitudeButton.setTooltip(Tooltip.create(text("set_altitude_tip")));
        circularizeButton = addPanelButton("circularize_button", 1, () -> planAltitude(true));
        circularizeButton.setTooltip(Tooltip.create(text("circularize_tip")));
        matchPlaneButton = addPanelButton("match_plane_button", 0, () -> addPlannedNode(planeChange));
        hohmannButton = addPanelButton("hohmann_button", 1, () -> addPlannedNode(window == null ? null : window.node()));
        executeButton = addPanelButton("execute_button", 0, () -> send(Optional.ofNullable(draft)));
        cancelButton = addPanelButton("cancel_button", 0, () -> send(Optional.empty()));
        removeShipButton = addWidget(Button.builder(text("remove_ship"), button -> requestShipRemoval())
                .bounds(panelLeft + PANEL_PADDING, 0, panelWidth - 2 * PANEL_PADDING, BUTTON_HEIGHT).build(MapButton::new));
        renameShipButton = addWidget(Button.builder(Component.translatable("ship_name.blockspaceprogram.rename"),
                button -> openShipRename())
                .bounds(panelLeft + PANEL_PADDING, 0, panelWidth - 2 * PANEL_PADDING, BUTTON_HEIGHT).build(MapButton::new));
        remoteControlButton = addWidget(Button.builder(Component.translatable("remote.blockspaceprogram.start"),
                button -> beginRemoteControl())
                .bounds(panelLeft + PANEL_PADDING, 0, panelWidth - 2 * PANEL_PADDING, BUTTON_HEIGHT).build(MapButton::new));
        addMapButton("overview", OrbitalMapIcon.SYSTEM, 0, 3, BUTTON_Y, () -> scene.focus(null));
        focusShipButton = addMapButton("focus_ship", OrbitalMapIcon.SHIP, 1, 3, BUTTON_Y,
                () -> scene.focus(new Contact(null, selectedShip)));
        addMapButton("focus_body", OrbitalMapIcon.PLANET, 2, 3, BUTTON_Y, this::focusBody);
        int columns = singleRow ? 5 : 3;
        jumpNodeButton = addMapButton(JUMPS.get(0), null, 0, columns, jumpY, () -> jumpTo(nodeJumpSeconds()));
        jumpApoapsisButton = addMapButton(JUMPS.get(1), null, 1, columns, jumpY,
                () -> jumpTo(apsisJumpSeconds(Kind.APOAPSIS, ClientOrbitalState.orbitSeconds(0))));
        jumpPeriapsisButton = addMapButton(JUMPS.get(2), null, 2, columns, jumpY,
                () -> jumpTo(apsisJumpSeconds(Kind.PERIAPSIS, ClientOrbitalState.orbitSeconds(0))));
        jumpSoiButton = addMapButton(JUMPS.get(3), null, singleRow ? 3 : 0, singleRow ? 5 : 2, lastRow,
                () -> jumpTo(soiJumpSeconds(ClientOrbitalState.orbitSeconds(0))));
        jumpClosestButton = addMapButton(JUMPS.get(4), null, singleRow ? 4 : 1, singleRow ? 5 : 2, lastRow,
                () -> jumpTo(OrbitalMapJump.beforeClosest(coastApproach)));
        int stopWidth = font.width(text("warp_stop")) + 10;
        int stopLeft = panelLeft + panelWidth - PANEL_PADDING - stopWidth;
        slowerButton = addWarpButton(Component.literal("−"), panelLeft + PANEL_PADDING, BUTTON_HEIGHT, "slower");
        fasterButton = addWarpButton(Component.literal("+"), stopLeft - PANEL_GAP - BUTTON_HEIGHT, BUTTON_HEIGHT, "faster");
        stopButton = addWarpButton(text("warp_stop"), stopLeft, stopWidth, "stop");
        refresh(true);
        layoutPanel(ClientOrbitalState.orbitSeconds(0), null, OrbitalMapNodeMarker.placements(forecast, referenceNormal));
        if (first && (selectedShip != null || target != null)) {
            focusBody();
        }
    }

    private Button addNodeButton(String label, String tooltip, int offset, int step) {
        return addWidget(Button.builder(text(label), button -> cycleNode(step))
                .tooltip(Tooltip.create(text(tooltip)))
                .bounds(panelLeft + offset, 0, 16, BUTTON_HEIGHT).build(MapButton::new));
    }

    private Button addPanelButton(String label, int column, Runnable action) {
        int buttonWidth = (panelWidth - 2 * PANEL_PADDING - 3) / 2;
        return addWidget(Button.builder(text(label), button -> action.run())
                .bounds(panelLeft + PANEL_PADDING + column * (buttonWidth + 3), 0, buttonWidth, BUTTON_HEIGHT).build(MapButton::new));
    }

    private EditBox addDecimalField(String label, String unit) {
        int left = panelLeft + panelWidth / 2;
        int right = panelLeft + panelWidth - PANEL_PADDING - font.width(text(unit)) - 4;
        var field = new EditBox(font, left, 0, right - left, FIELD_HEIGHT, text(label));
        field.setMaxLength(24);
        field.setFilter(value -> DECIMAL.matcher(value).matches());
        field.setTextShadow(false);
        field.setTextColorUneditable(MUTED);
        return addWidget(field);
    }

    private Button addAutomaticButton(Runnable toggle) {
        var label = text("automatic_off");
        int buttonWidth = font.width(label) + 10;
        return addWidget(Button.builder(label, button -> toggle.run())
                .tooltip(Tooltip.create(text("automatic_tip")))
                .bounds(panelLeft + panelWidth - PANEL_PADDING - buttonWidth, 0, buttonWidth, BUTTON_HEIGHT).build(MapButton::new));
    }

    private void updateAutomaticButton(Button button, @Nullable Burn burn, double now) {
        button.visible = livePlan != null && burn != null;
        if (!button.visible) {
            return;
        }
        var phase = livePlan.displayPhase(burn, now);
        var label = switch (phase) {
            case NONE, READY -> text("automatic_off");
            default -> Component.translatable("flight.blockspaceprogram.instruments.maneuver." + phase.id());
        };
        boolean enabled = !isExpired(burn, now) && livePlan.canToggleAutomatic(burn);
        if (!label.equals(button.getMessage()) || enabled != button.active) {
            button.setMessage(label);
            button.setWidth(font.width(label) + 10);
            button.setX(panelLeft + panelWidth - PANEL_PADDING - button.getWidth());
            var tip = phase == Phase.CANCELLED ? text("automatic_cancelled_tip",
                    Component.keybind("key.blockspaceprogram.throttle_up"))
                    : !enabled ? null : text(livePlan.canIgniteAutomatically(burn) ? "automatic_disable_tip" : "automatic_tip");
            button.setTooltip(tip == null ? null : Tooltip.create(tip));
        }
        button.active = enabled;
    }

    private void toggleAutomatic(@Nullable Burn burn) {
        if (livePlan != null && burn != null && !isExpired(burn, ClientOrbitalState.orbitSeconds(0))) {
            livePlan.toggleAutomatic(burn);
        }
    }

    private Button addMapButton(String label, @Nullable OrbitalMapIcon icon, int column, int columns, int y, Runnable action) {
        int span = mapBounds.right() - mapBounds.left() + 3;
        int left = column * span / columns;
        int right = (column + 1) * span / columns - 3;
        return addRenderableWidget(Button.builder(text(label), button -> action.run())
                .bounds(MAP_LEFT + left, y, right - left, BUTTON_HEIGHT).build(builder -> new MapButton(builder, icon)));
    }

    private Button addWarpButton(Component label, int left, int width, String command) {
        return addRenderableWidget(Button.builder(label, button -> sendWarpCommand(command))
                .bounds(left, BUTTON_Y, width, BUTTON_HEIGHT).build(MapButton::new));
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
        if (remoteQueryDelay > 0) {
            remoteQueryDelay--;
        }
        refresh(false);
    }

    private void refresh(boolean changed) {
        refresh(changed, ClientOrbitalState.orbitSeconds(0));
    }

    private void refresh(boolean changed, double now) {
        var system = ClientOrbitalState.system();
        shipNames = ClientShipNames.visible();
        var stored = ClientOrbitalState.ships();
        var live = ClientOrbitalState.liveShip();
        // The last sample from the departure level can still be visible when the level changes.
        var sampleLevel = live == null ? minecraft.level : ClientOrbitalState.liveShipLevel();
        if (lastLevel != sampleLevel) {
            scene.resetShipMotion();
            lastLevel = sampleLevel;
        }
        var contacts = OrbitalRegionClient.contacts(minecraft.level);
        boolean remoteControl = RemoteControlClient.supported();
        boolean shipsChanged = !lastShips.equals(stored) || lastLiveShip != live || lastContacts != contacts;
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
            contactOnly.clear();
            if (contacts != null) {
                double seconds = contacts.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND;
                for (var contact : contacts.ships()) {
                    if (!ships.containsKey(contact.id())) {
                        var body = system.centerAt(contact.state().position(), seconds);
                        var sample = new FlightTrajectory(contact.id(), body.id(), contacts.orbitTicks(), contact.state());
                        ships.put(contact.id(), OrbitalMapShip.live(system, body, sample));
                        if (!remoteControl) {
                            contactOnly.add(contact.id());
                        }
                    }
                }
            }
            lastContacts = contacts;
            lastLiveShip = live;
        }
        if (selectedShip == null) {
            selectShip(live == null ? sortedShips().stream().findFirst().orElse(null) : live.sample().ship());
        }
        var selection = selectedShip == null ? systemTarget : ClientRendezvous.target(selectedShip);
        if (!Objects.equals(target, selection)) {
            target = selection;
            scene.targetChanged();
            selectedMarker = null;
            changed = true;
        }
        // A handoff can temporarily remove a ship from the stream while its destination loads.
        var selected = selectedView();
        armed = selected == null ? null : OrbitalMapOrbits.maneuver(selected.maneuver().orElse(null));
        if (armed != null) {
            draft = null;
        }
        livePlan = selected != null && selected == live ? ClientOrbitalState.maneuverPlan(selectedShip) : null;
        var single = selected == null ? null : armed == null ? draft : armed;
        burns = livePlan != null ? livePlan.burns() : single == null ? List.of() : List.of(single);
        if (selectedBurn == null || !burns.contains(selectedBurn)) {
            altitudeFeedback = null;
            selectedBurn = burns.stream().filter(burn -> !isExpired(burn, now)).findFirst()
                    .orElse(burns.isEmpty() ? null : burns.getFirst());
        }
        boolean expiredSinceForecast = burns.stream().anyMatch(burn -> burn.seconds() >= lastForecast && burn.seconds() < now);
        if (changed || shipsChanged || lastSystem != system || now < lastForecast || now >= lastForecast + 1 || expiredSinceForecast) {
            lastSystem = system;
            lastForecast = now;
            updateForecast(system, selected, now);
            updateBudget(selected, now);
        }
        int selectableShips = ships.size() - contactOnly.size();
        shipButton.active = selectableShips > 1 || selected == null && selectableShips > 0;
        focusShipButton.active = selected != null;
        updatePlanningButton(matchPlaneButton, planeChange, planeBlocked, "match_plane_tip", now);
        updatePlanningButton(hohmannButton, window == null ? null : window.node(), transferBlocked, "hohmann_tip", now);
        clearButton.visible = previousNode.visible = nextNode.visible = selectedBurn != null;
        clearButton.active = armed == null && selectedBurn != null;
        int index = selectedBurn == null ? -1 : burns.indexOf(selectedBurn);
        previousNode.active = index > 0;
        nextNode.active = index >= 0 && index < burns.size() - 1;
        executeButton.visible = selected != null && !selected.isLive() && armed == null;
        executeButton.active = executeButton.visible && !awaitingServer && draft != null && draft.seconds() > now
                && forecast != null && forecast.preview() != null && !forecast.preview().legs().isEmpty()
                && budget != null && budget.supplied() && budget.seconds() > 0 && !propulsion.thrustCancels();
        cancelButton.visible = armed != null;
        cancelButton.active = cancelButton.visible && !awaitingServer;
        var connection = minecraft.getConnection();
        renameShipButton.visible = selected != null && !contactOnly.contains(selectedShip) && connection != null
                && OrbitalNetworking.supportsShipRename(connection);
        removeShipButton.visible = selected != null && !selected.isLive() && connection != null
                && OrbitalNetworking.supportsShipRemoval(connection);
        removeShipButton.active = removeShipButton.visible && !awaitingRemoval;
        boolean confirmingRemoval = confirmingRemoval();
        if (!confirmingRemoval && removalConfirmationUntil != Long.MIN_VALUE) {
            removalConfirmationUntil = Long.MIN_VALUE;
            removalFeedback = null;
        }
        removeShipButton.setMessage(text(confirmingRemoval ? "confirm_remove_ship" : "remove_ship"));
        removeShipButton.setTooltip(Tooltip.create(text("remove_ship_tip")));
        refreshRemoteControlButton(selected);
        refreshWarpButtons(selected, now);
        refreshFields(now);
    }

    private void refreshWarpButtons(@Nullable OrbitalMapShip selected, double now) {
        var server = minecraft.getSingleplayerServer();
        WarpResult jumpStatus;
        if (server == null || server.isPublished()) {
            warpCheck = null;
            warpControls = null;
            jumpStatus = WarpResult.MULTIPLAYER;
        } else {
            if (minecraft.player != null && (warpCheck == null || warpCheck.isDone())) {
                if (warpCheck != null) {
                    warpControls = warpCheck.getNow(null);
                }
                var pilot = minecraft.player.getUUID();
                warpCheck = server.submit(() -> OrbitalTimeWarp.controls(server, pilot));
            }
            jumpStatus = warpControls == null ? WarpResult.FORBIDDEN : warpControls.jump();
        }
        var checking = jumpStatus == WarpResult.MULTIPLAYER ? warpText("multiplayer") : text("warp_checking");
        updateWarpButton(slowerButton, warpControls == null ? checking : warpControls.slowerBlocked(), "warp_slower");
        updateWarpButton(fasterButton, warpControls == null ? checking : warpControls.fasterBlocked(), "warp_faster");
        updateWarpButton(stopButton, warpControls == null ? checking : warpControls.stopBlocked(), "warp_stop_tip");

        boolean orbitSelected = selected != null && selected.orbit() != null && (selected != lastLiveShip
                || minecraft.level != null && minecraft.level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE));
        Component blocked = switch (jumpStatus) {
            case MULTIPLAYER -> warpText("multiplayer");
            case NOT_COASTING -> warpText("coast");
            case RECOVERY -> warpText("recovery");
            case UNSAFE_POSITION -> warpText("position");
            case BUSY -> text("warp_busy");
            case STARTED -> orbitSelected ? null : text("warp_select_orbit");
            default -> warpControls == null ? checking : warpControls.slowerBlocked();
        };
        updateJumpButton(jumpNodeButton, nodeJumpSeconds(), now, blocked, "warp_node_tip", "warp_no_node");
        updateJumpButton(jumpApoapsisButton, apsisJumpSeconds(Kind.APOAPSIS, now), now, blocked,
                "warp_apoapsis_tip", "warp_no_apsis");
        updateJumpButton(jumpPeriapsisButton, apsisJumpSeconds(Kind.PERIAPSIS, now), now, blocked,
                "warp_periapsis_tip", "warp_no_apsis");
        updateJumpButton(jumpSoiButton, soiJumpSeconds(now), now, blocked, "warp_soi_tip", "warp_no_soi");
        updateJumpButton(jumpClosestButton, OrbitalMapJump.beforeClosest(coastApproach), now, blocked,
                "warp_closest_tip", target == null ? "warp_no_target" : "warp_no_closest");
    }

    private static void updateWarpButton(Button button, @Nullable Component blocked, String tip) {
        button.active = blocked == null;
        button.setTooltip(Tooltip.create(blocked == null ? text(tip) : blocked));
    }

    private static Component warpText(String key) {
        return Component.translatable("orbit.blockspaceprogram.warp." + key);
    }

    private static void updateJumpButton(Button button, double seconds, double now, @Nullable Component blocked,
                                         String tip, String missing) {
        Component disabled = blocked != null ? blocked : !Double.isFinite(seconds) ? text(missing)
                : seconds <= now ? text("warp_too_close") : null;
        updateWarpButton(button, disabled, tip);
    }

    private double nodeJumpSeconds() {
        return selectedBurn != null && hasPlacement(selectedBurn)
                ? OrbitalMapJump.beforeNode(selectedBurn, budget) : Double.NaN;
    }

    private double apsisJumpSeconds(Kind kind, double now) {
        return forecast == null ? Double.NaN : forecast.coast().markers().stream()
                .filter(marker -> marker.kind() == kind && marker.seconds() >= now)
                .mapToDouble(marker -> marker.seconds() - 10).min().orElse(Double.NaN);
    }

    private double soiJumpSeconds(double now) {
        return forecast == null ? Double.NaN : OrbitalMapJump.nextSoi(forecast.coast(), now);
    }

    private void jumpTo(double seconds) {
        if (Double.isFinite(seconds) && seconds > ClientOrbitalState.orbitSeconds(0)) {
            // Brigadier's double reader accepts decimal notation.
            sendWarpCommand("to " + BigDecimal.valueOf(seconds).toPlainString());
        }
    }

    private void sendWarpCommand(String command) {
        if (minecraft.player != null) {
            minecraft.player.connection.sendCommand("bsp_warp " + command);
        }
    }

    private void updateBudget(@Nullable OrbitalMapShip selected, double now) {
        liveStage = -1;
        propulsion = selected == null ? null : selected.propulsion().orElse(null);
        budget = null;
        estimatedExecution = ManeuverThrottle.Plan.MAIN_ENGINE;
        if (selected == null || selectedBurn == null || isExpired(selectedBurn, now)) {
            return;
        }
        if (selected.isLive()) {
            var ship = liveEntity(selected);
            if (ship != null) {
                FuelTransferClient.requestReading(ship);
                liveStage = ship.activeStage();
                var reading = FuelTransferClient.reading(ship);
                propulsion = OrbitalShipPropulsion.estimateLive(ship, reading);
                var prediction = predictedNode(forecast, selectedBurn);
                var toWorld = !ship.rcsEnabled() || prediction == null ? null : ClientManeuver.worldAxes(ship, now);
                if (toWorld != null) {
                    var direction = prediction.frame().toInertial(selectedBurn.deltaV()).normalize();
                    double generation = propulsion == null ? 0 : propulsion.generation();
                    estimatedExecution = SableShipCamera.estimateManeuver(ship, reading, toWorld.apply(OrbitalMapOrbits.minecraftVector(direction)),
                            selectedBurn.deltaV().length(), Math.max(generation, ship.netPower()));
                }
            }
        }
        if (propulsion != null) {
            budget = ManeuverBudget.estimate(propulsion, pendingBurns(), selectedBurn, now);
        }
    }

    private void updateForecast(OrbitalSystem system, @Nullable OrbitalMapShip selected, double now) {
        CelestialBody targetBody = target == null || target.body() == null ? null : system.findBody(target.body());
        var targetShip = target == null ? null : ships.get(target.ship());
        var selectedOrbit = selected == null ? null : selected.orbit();
        var targetOrbit = targetBody != null ? targetBody.orbit() : targetShip == null ? null : targetShip.orbit();
        var current = selectedOrbit == null ? null : new OrbitalMapOrbits(system, selectedOrbit);
        var destination = targetOrbit == null ? null : new OrbitalMapOrbits(system, targetOrbit);
        referenceNormal = destination == null ? OrbitVector.NORTH : destination.normal();
        forecast = current == null ? null
                : OrbitalMapForecast.calculatePlan(current, selected.isLive(), pendingBurns(), referenceNormal, now);
        if (livePlan != null && forecast != null) {
            livePlan.rememberPositions(forecast);
        }
        targetForecast = targetShip == null || destination == null ? null
                : OrbitalMapForecast.calculate(destination, targetShip.isLive(),
                        OrbitalMapOrbits.maneuver(targetShip.maneuver().orElse(null)),
                        current == null ? OrbitVector.NORTH : current.normal(), now);
        updatePlanning(system, selectedOrbit, targetOrbit, targetBody, now);
        if (forecast == null) {
            approach = coastApproach = null;
        } else {
            var planned = forecast.planned();
            approach = forecastApproach(system, planned, targetBody, targetShip, destination, now);
            coastApproach = planned == forecast.coast() ? approach
                    : forecastApproach(system, forecast.coast(), targetBody, targetShip, destination, now);
        }
    }

    @Nullable
    private static Approach forecastApproach(OrbitalSystem system, Track<ResourceLocation> track,
            @Nullable CelestialBody targetBody, @Nullable OrbitalMapShip targetShip,
            @Nullable OrbitalMapOrbits destination, double now) {
        if (targetBody != null) {
            return OrbitalMapForecast.closest(track,
                    seconds -> OrbitalMapOrbits.motion(system.bodyState(targetBody.id(), seconds)), targetBody.radius());
        }
        if (targetShip != null && destination != null) {
            var targetPath = OrbitalMapForecast.ephemeris(destination, targetShip.isLive(),
                    OrbitalMapOrbits.maneuver(targetShip.maneuver().orElse(null)), now, track.to());
            return OrbitalMapForecast.closest(track, targetPath);
        }
        return null;
    }

    private void updatePlanning(OrbitalSystem system, @Nullable Orbit from, @Nullable Orbit targetOrbit,
                                @Nullable CelestialBody targetBody, double now) {
        planeChange = null;
        window = null;
        phase = null;
        relativeInclination = Double.NaN;
        if (from == null || targetOrbit == null) {
            planeBlocked = transferBlocked = text(from == null ? "planning_no_ship_orbit" : "planning_no_target_orbit");
            return;
        }

        double planningTime = Math.max(now, from.elements().epochSeconds());
        double earliest = now + OrbitalPlanner.NODE_LEAD_SECONDS;
        var pending = pendingBurns();
        var last = pending.isEmpty() ? null : pending.getLast();
        if (last != null && last.seconds() >= planningTime) {
            var nodes = forecast.nodes();
            var predicted = nodes.isEmpty() ? null : nodes.getLast();
            var after = predicted == null || !predicted.burn().equals(last) ? null : predicted.after();
            if (after == null || after.legs().isEmpty()) {
                planeBlocked = transferBlocked = text("planning_no_post_burn_orbit");
                return;
            }
            // Use the conic just after the burn. Later legs can already be inside another body's sphere of influence.
            from = ((OrbitalMapOrbits) after.legs().getFirst().conic()).orbit();
            planningTime = last.seconds();
            earliest = Math.max(earliest, last.seconds() + MIN_NODE_GAP);
        }
        earliest = Math.max(earliest, planningTime);
        relativeInclination = OrbitalPlanner.relativeInclination(from, targetOrbit);
        if (!Double.isFinite(relativeInclination)) {
            planeBlocked = transferBlocked = text("planning_different_center");
            return;
        }

        planeChange = OrbitalPlanner.matchPlane(system, from, targetOrbit, earliest);
        planeBlocked = planeChange != null ? null : relativeInclination < OrbitalPlanner.MIN_PLANE_CHANGE_INCLINATION
                ? text("match_plane_aligned") : text("match_plane_no_crossing");
        transferBlocked = switch (OrbitalPlanner.transferEligibility(from, targetOrbit)) {
            case DIFFERENT_CENTER -> text("planning_different_center");
            case SHIP_ECCENTRICITY -> text("hohmann_ship_eccentricity", number(from.elements().eccentricity(), 3));
            case TARGET_ECCENTRICITY -> text("hohmann_target_eccentricity", number(targetOrbit.elements().eccentricity(), 3));
            case INCLINATION -> text("hohmann_inclination", number(Math.toDegrees(relativeInclination), 2));
            case AXIS_SEPARATION -> text("hohmann_axis_separation",
                    number(Math.abs(from.elements().semiMajorAxis() - targetOrbit.elements().semiMajorAxis()), 3));
            case AVAILABLE -> null;
        };
        if (transferBlocked == null) {
            if (targetBody == null) {
                window = OrbitalPlanner.hohmann(system, from, targetOrbit, planningTime, earliest);
                transferBlocked = window == null ? text("hohmann_no_window") : null;
            } else {
                double altitude = targetBody.radius() * ShipClientConfig.ENCOUNTER_PERIAPSIS_RATIO.get();
                double periapsis = targetBody.radius() + altitude;
                window = OrbitalPlanner.hohmann(system, from, targetBody, periapsis, planningTime, earliest);
                if (window == null) {
                    transferBlocked = text(periapsis >= system.sphereOfInfluence(targetBody.id())
                            ? "hohmann_periapsis_outside_soi" : "hohmann_no_encounter", distance(altitude));
                }
            }
            if (window == null) {
                phase = OrbitalPlanner.transferPhase(system, from, targetOrbit, planningTime);
            }
        }
    }

    private void updatePlanningButton(Button button, @Nullable ManeuverNode node, @Nullable Component blocked,
                                      String tooltip, double now) {
        if (blocked == null && node != null) {
            if (armed != null || awaitingServer || livePlan == null && draft != null) {
                blocked = text("planning_single_node");
            } else if (burns.size() >= MAX_NODES) {
                blocked = text("planning_node_limit", MAX_NODES);
            } else if (node.seconds() <= now || !canAdd(node.seconds())) {
                blocked = text("planning_node_time");
            } else if (node.seconds() > now + ManeuverNode.MAX_LEAD_SECONDS) {
                blocked = text("planning_lead_limit", duration(node.seconds() - now));
            } else if (!node.valid()) {
                blocked = text("planning_delta_v_limit");
            }
        }
        button.active = blocked == null && node != null;
        button.setTooltip(Tooltip.create(blocked == null ? text(tooltip) : blocked));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        double now = ClientOrbitalState.orbitSeconds(partialTick);
        int backgroundX = menu == null ? mouseX : -1;
        int backgroundY = menu == null ? mouseY : -1;
        graphics.fillGradient(0, 0, width, height, 0xff0c1827, 0xff060c15);
        drawHeader(graphics, now);
        var nodeMarkers = OrbitalMapNodeMarker.placements(forecast, referenceNormal);
        landing = landingImpact(selectedShip, now);
        var data = new OrbitalMapScene.Data(selectedShip, target, forecast, targetForecast, approach, burns, selectedBurn,
                livePlan, armed != null, nodeMarkers, dragPath, selectedMarker, snapAllowed(now),
                landing, target == null ? null : landingImpact(target.ship(), now));
        var main = minecraft.getMainRenderTarget();
        var viewLabel = scene.render(graphics, font, mapBounds, main.viewWidth / (double) width,
                main.viewHeight / (double) height, backgroundX, backgroundY, ClientOrbitalState.system(), ships, shipNames, data, now);
        graphics.renderOutline(mapBounds.left() - 1, mapBounds.top() - 1, mapBounds.right() - mapBounds.left() + 2,
                Math.max(1, mapBounds.bottom() - mapBounds.top() + 2), BORDER);
        graphics.fill(panelLeft, PANEL_TOP, panelLeft + panelWidth, panelBottom(), PANEL);
        graphics.renderOutline(panelLeft, PANEL_TOP, panelWidth, panelBottom() - PANEL_TOP, BORDER);
        int rateCenter = (slowerButton.getX() + slowerButton.getWidth() + fasterButton.getX()) / 2;
        graphics.drawCenteredString(font, OrbitalTimeWarpHud.rate() + "×", rateCenter, BUTTON_Y + 5,
                OrbitalTimeWarpHud.rate() > 1 ? PLAN : WHITE);
        drawSection(graphics, PANEL_TOP + 2, OrbitalMapIcon.SHIP, SHIP);
        graphics.drawString(font, heading("ship_section"), panelLeft + PANEL_PADDING + 13, PANEL_TOP + 7, SHIP, false);
        layoutPanel(now, viewLabel, nodeMarkers).render(graphics, backgroundX, backgroundY, partialTick);
        super.render(graphics, backgroundX, backgroundY, partialTick);
        FlightCaptionClient.render(graphics);
        if (menu != null) {
            // Glyphs and widgets already occupy the depth buffer by the time the list is rendered.
            graphics.flush();
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, MENU_Z);
            menu.render(graphics, mouseX, mouseY, partialTick);
            graphics.flush();
            graphics.pose().popPose();
        }
    }

    private void drawHeader(GuiGraphics graphics, double now) {
        graphics.fillGradient(0, 0, width, 22, 0xff192e43, 0xff102134);
        graphics.fill(0, 22, width, 23, BORDER);
        OrbitalMapIcon.PLANET.draw(graphics, MAP_LEFT, 7, SHIP);
        var name = title.copy().withStyle(ChatFormatting.BOLD);
        graphics.drawString(font, name, MAP_LEFT + 14, 8, WHITE, false);
        int left = MAP_LEFT + 14 + font.width(name) + 5;
        var time = duration(now);
        var clock = text("clock", time);
        int clockLeft = width - 8 - font.width(clock);
        var rate = OrbitalTimeWarpHud.label();
        if (font.width(rate) + 14 > clockLeft - 18 - left) {
            rate = OrbitalTimeWarpHud.compactLabel();
        }
        if (font.width(rate) > clockLeft - 18 - left) {
            clock = Component.literal(time);
            clockLeft = width - 8 - font.width(clock);
        }
        OrbitalMapIcon.CLOCK.draw(graphics, clockLeft - 13, 7, MUTED);
        graphics.drawString(font, clock, clockLeft, 8, WHITE, false);
        int space = clockLeft - 18 - left - font.width(rate);
        int x = left + (space >= 14 ? space + 14 : space) / 2;
        int color = OrbitalTimeWarpHud.rate() > 1 ? PLAN : SHIP;
        if (space >= 14) OrbitalMapIcon.WARP.draw(graphics, x - 14, 7, color);
        graphics.drawString(font, rate, x, 8, color, false);
    }

    private void drawSection(GuiGraphics graphics, int top, @Nullable OrbitalMapIcon icon, int color) {
        int right = panelLeft + panelWidth;
        graphics.fill(panelLeft + 1, top - 1, right - 1, top + BUTTON_HEIGHT + 1, 0xff162b3f);
        graphics.fill(panelLeft + 1, top, panelLeft + 3, top + BUTTON_HEIGHT, color);
        if (icon != null) icon.draw(graphics, panelLeft + PANEL_PADDING, top + 4, color);
    }

    private PanelLayout layoutPanel(double now, @Nullable Component viewLabel, Map<Burn, OrbitalMapNodeMarker> nodeMarkers) {
        var layout = new PanelLayout();
        var system = ClientOrbitalState.system();
        var selected = selectedView();
        drawShip(layout, system, selected, now);
        if (renameShipButton.visible) {
            layout.controls(BUTTON_HEIGHT + 2, renameShipButton);
        }
        if (renameFeedback != null) {
            layout.line(renameFeedback, MUTED);
        }
        if (remoteControlButton.visible) {
            layout.controls(BUTTON_HEIGHT + 2, remoteControlButton);
        }
        if (removeShipButton.visible) {
            layout.controls(BUTTON_HEIGHT, removeShipButton);
        }
        if (removalFeedback != null) {
            layout.line(removalFeedback, MUTED);
        }
        if (viewLabel != null) {
            layout.line(viewLabel, MUTED);
        }

        layout.section("target_section", OrbitalMapIcon.TARGET, TARGET, targetButton);
        drawTarget(layout, system, now);
        layout.controls(BUTTON_HEIGHT, matchPlaneButton, hohmannButton);

        layout.section("node_section", OrbitalMapIcon.NODE, PLAN, previousNode, nextNode, clearButton);
        for (int index = 0; index < nodeRows.length; index++) {
            var row = nodeRows[index];
            var burn = index < burns.size() ? burns.get(index) : null;
            var toggle = nodeAutomatic[index];
            updateAutomaticButton(toggle, burn, now);
            row.visible = burn != null;
            if (row.visible) {
                row.setWidth(layout.contentWidth() - (toggle.visible ? toggle.getWidth() + PANEL_GAP : 0));
                row.update(burn, nodeMarkers.get(burn), now);
                layout.controls(toggle.visible ? Math.max(row.getHeight(), toggle.getHeight()) : row.getHeight(), row, toggle);
            }
        }
        updateAutomaticButton(automaticButton, selectedBurn, now);
        drawNodeEditor(layout, now, selected);
        if (executeButton.visible || cancelButton.visible) {
            layout.controls(BUTTON_HEIGHT, executeButton, cancelButton);
        }
        if (feedback != null) {
            layout.line(text("result." + feedback.name().toLowerCase(Locale.ROOT)), PLAN);
        }
        panelLayout = layout;
        setPanelScroll(panelScroll);
        return layout;
    }

    private void drawShip(PanelLayout layout, OrbitalSystem system, @Nullable OrbitalMapShip selected, double now) {
        if (selected == null) {
            layout.line(text("empty"), MUTED);
            return;
        }
        var orbit = selected.orbit();
        var body = system.body(selected.center());
        var elements = orbit == null ? null : orbit.elements();
        boolean live = selected.isLive();
        double altitude = live ? selected.position(system, now).distanceTo(system.bodyState(body.id(), now).position()) - body.radius()
                : system.relativeState(orbit, now).position().length() - body.radius();
        var altitudeText = text("altitude", altitude(altitude, live));
        layout.shipLine(selectedShip, SHIP, name -> text("selected", name, bodyName(body.id())));
        if (elements == null) {
            layout.line(text(selected.status() == OrbitalMapShip.FlightStatus.LANDED ? "landed" : "vertical_flight"), WHITE);
            layout.line(altitudeText, WHITE);
            if (landing != null) layout.line(landing.time(now), WHITE);
        } else {
            var apsides = selected.apsides(body.radius());
            boolean showPeriapsis = Double.isFinite(apsides.periapsis());
            layout.pair(showPeriapsis ? text("periapsis", altitude(apsides.periapsis(), live)) : altitudeText,
                    text("apoapsis", altitude(apsides.apoapsis(), live)));
            var impact = forecast == null ? null : forecast.coast().impact();
            var period = text("period", duration(elements.period(body.gravitationalParameter())));
            if (landing != null) {
                layout.line(landing.time(now), WHITE);
            } else if (impact != null) {
                layout.line(text("surface_time", duration(impact.seconds() - now)), WHITE);
            } else if (showPeriapsis) {
                layout.pair(altitudeText, period);
            } else {
                layout.line(period, WHITE);
            }
            if (elements.eccentricity() < 1) {
                layout.line(text("inclination", FlightInstrumentReadouts.inclination(elements.inclination())), WHITE);
            }
        }
        if (propulsion != null) {
            layout.line(text("propellant", number(propulsion.fuel(), 1), energy(propulsion.electric()),
                    number(propulsion.generation(), 1)), MUTED);
        }
    }

    private void drawTarget(PanelLayout layout, OrbitalSystem system, double now) {
        if (target == null) {
            layout.line(text("no_target"), MUTED);
            return;
        }
        if (target.ship() == null) {
            layout.line(target.label(shipNames), TARGET);
        } else {
            layout.shipLine(target.ship(), TARGET, name -> text("vessel", name));
        }
        if (Double.isFinite(relativeInclination)) {
            layout.line(text("relative_inclination", number(Math.toDegrees(relativeInclination), 2)), TARGET);
        }
        if (window != null) {
            layout.line(text("phase", degrees(window.currentPhase()), degrees(window.departurePhase())), TARGET);
        } else if (phase != null) {
            layout.line(text("phase_only", degrees(phase)), TARGET);
        }
        if (approach != null) {
            var label = "closest";
            if (target.body() != null && system.body(target.body()).orbit() != null
                    && approach.distance() < system.sphereOfInfluence(target.body())) {
                label = "encounter";
            }
            layout.line(text(label, distance(approach.distance()), number(approach.relativeSpeed(), 0)), TARGET);
            layout.line(text(approach.contact() ? "surface_time" : "approach_time", duration(approach.seconds() - now)), MUTED);
        }
    }

    private void drawNodeEditor(PanelLayout layout, double now, @Nullable OrbitalMapShip selected) {
        if (selected == null || selected.isLive() && livePlan == null) {
            layout.line(text("planning_no_ship_orbit"), MUTED);
            return;
        }
        boolean live = selected.isLive();
        var orbit = selected.orbit();
        if (selectedBurn == null) {
            if (orbit != null) {
                layout.line(window == null ? text("place_node") : text("window", duration(window.node().seconds() - now)), MUTED);
            }
            return;
        }

        var node = selectedBurn;
        boolean expired = isExpired(node, now);
        layout.y += 3;
        drawAfterBurn(layout, node, "after_burn", now);
        if (burns.size() > 1) {
            drawAfterBurn(layout, burns.getLast(), "after_last_burn", now);
        }
        if (automaticButton.visible) {
            layout.controls(BUTTON_HEIGHT + 2, automaticButton);
        }
        var unit = text("delta_v_unit");
        for (int axis = 0; axis < AXES.length; axis++) {
            drawDecimalField(layout, fields[axis], text(AXIS_NAMES[axis]), unit,
                    expired ? OrbitalMapScene.EXPIRED : OrbitalMapScene.axisColor(axis));
        }
        drawDecimalField(layout, altitudeField, text("target_altitude"), text("altitude_unit"), WHITE);
        layout.controls(BUTTON_HEIGHT + 2, setAltitudeButton, circularizeButton);
        if (altitudeFeedback != null) {
            layout.line(altitudeFeedback, RED);
        }
        var amount = number(node.deltaV().length(), 2);
        boolean burning = armed != null && orbit != null && node.seconds() < Math.max(now, orbit.elements().epochSeconds());
        if (expired || armed != null) {
            var summary = expired ? text("expired_delta_v", amount) : burning ? text("burning", amount)
                    : text("armed", duration(node.seconds() - now), amount);
            layout.line(summary, expired ? OrbitalMapScene.EXPIRED : PLAN);
        }
        var execution = livePlan == null ? null : livePlan.execution(node);
        if (execution == null) {
            execution = estimatedExecution;
        }
        layout.line(text("execution." + execution.method().id()), WHITE);
        if (execution.method() == ManeuverThrottle.Method.RCS) {
            layout.line(text("rcs_burn_time", number(execution.rcsSeconds(), 2)), WHITE);
            return;
        }
        if (expired) {
            return;
        }
        if (!burning && !hasPlacement(node)) {
            if (altitudeFeedback == null) {
                layout.line(text("node_unreachable"), MUTED);
            }
            return;
        }
        if (budget == null) {
            layout.line(text("no_propulsion_estimate"), MUTED);
            return;
        }
        if (!live && propulsion.thrustCancels()) {
            layout.line(text("result.no_thrust"), RED);
            return;
        }
        boolean supplied = budget.supplied();
        var burn = live ? text(supplied ? "burn_time" : "burn_until_empty", number(budget.seconds(), 2))
                : text("burn", number(budget.seconds(), 2), number(budget.fuel(), 1), energy(budget.electric()));
        layout.line(burn, supplied ? WHITE : RED);
        if (live) {
            var remaining = number(Math.abs(budget.remainingDeltaV()), 2);
            var label = supplied ? liveStage < 0 ? text("stage_remaining", remaining)
                    : text("stage_number_remaining", liveStage + 1, remaining)
                    : text("stage_shortfall", remaining);
            layout.line(label, supplied ? SHIP : RED);
        } else if (!supplied) {
            var key = propulsion.electricityLimits(node.deltaV().length()) ? "result.insufficient_electricity"
                    : "result.insufficient_fuel";
            layout.line(text(key), RED);
        }
    }

    private void drawDecimalField(PanelLayout layout, EditBox field, Component label, Component unit, int color) {
        int labelWidth = field.getX() - layout.left() - 4;
        int labelHeight = layout.wrap(label, layout.left(), layout.y + 2, labelWidth, color);
        int unitWidth = font.width(unit);
        layout.wrap(unit, panelLeft + panelWidth - PANEL_PADDING - unitWidth, layout.y + 2, unitWidth, MUTED);
        layout.controls(Math.max(FIELD_HEIGHT, labelHeight + 1) + 1, field);
    }

    private void drawAfterBurn(PanelLayout layout, Burn burn, String heading, double now) {
        var node = predictedNode(forecast, burn);
        var track = node == null ? null : node.after();
        var impact = track == null ? null : track.impact();
        Component result;
        if (impact != null) {
            result = text("surface_time", duration(impact.seconds() - now));
        } else if (track == null || track.legs().isEmpty()) {
            result = text("after_burn_unavailable");
        } else {
            var conic = track.legs().getFirst().conic();
            var periapsis = text("periapsis", distance(conic.periapsis() - conic.surfaceRadius()));
            result = Double.isFinite(conic.apoapsis())
                    ? periapsis.copy().append(" · ").append(text("apoapsis", distance(conic.apoapsis() - conic.surfaceRadius())))
                    : text("after_burn_escape", periapsis);
        }
        layout.line(text(heading, result), impact == null ? PLAN : RED);
    }

    private static Component heading(String key) {
        return text(key).copy().withStyle(ChatFormatting.BOLD);
    }

    private static Component legendName(Kind kind) {
        var marker = OrbitalMapNodeMarker.of(kind);
        return marker == null ? text(kind == Kind.IMPACT ? "legend_impact" : "warp_soi") : marker.label();
    }

    private int panelBottom() {
        return Math.max(PANEL_BODY_TOP + 1, height - 8);
    }

    private void setPanelScroll(int scroll) {
        if (panelLayout != null) {
            panelScroll = Math.clamp(scroll, 0, panelLayout.maxScroll());
            panelLayout.positionWidgets();
        }
    }

    private void scrollPanel(int scroll) {
        setPanelScroll(scroll);
        if (getFocused() instanceof AbstractWidget widget && widget.getY() < 0) {
            setFocused(null);
            refreshFields(ClientOrbitalState.orbitSeconds(0));
        }
    }

    private boolean hasPlacement(Burn burn) {
        return predictedNode(forecast, burn) != null;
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

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (menu != null) {
            lastMapClick = null;
            if (menu.isMouseOver(x, y)) {
                menu.mouseClicked(x, y, button);
            } else {
                closeTargetMenu();
            }
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && panelLayout != null && panelLayout.onScrollbar(x, y)) {
            lastMapClick = null;
            panelScrolling = true;
            scrollPanel(panelLayout.scrollAt(y));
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
                double now = ClientOrbitalState.orbitSeconds(0);
                pressedManeuver = maneuver;
                selectBurn(maneuver.burn(), now);
                rotating = false;
                if (maneuver.handle() != null) {
                    lastMapClick = null;
                }
                if (canEdit(now)) {
                    draggingHandle = maneuver.handle();
                    if (draggingHandle == null) {
                        startMovingNode(now);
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
        boolean handled = super.mouseClicked(x, y, button);
        if (menu != null) {
            // The parent sets focus to the button after its click callback opens the menu.
            setFocused(menu);
            setDragging(false);
        }
        return handled;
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
            if (!contactOnly.contains(hit.ship())) {
                shipPicked = true;
                selectShip(hit.ship());
                refresh(true);
            }
        } else {
            double now = ClientOrbitalState.orbitSeconds(0);
            var mark = scene.markerAt(x, y);
            if (mark != null) {
                if (!tryPlaceNode(mark.placementSeconds(), now)) {
                    var key = mark.key();
                    if (mapDoubleClick(key)) {
                        selectedMarker = key;
                        scene.centerOn(key);
                    } else {
                        selectedMarker = key.equals(selectedMarker) ? null : key;
                    }
                }
                return;
            }
            if (tryPlaceNode(orbitAt(x, y), now)) {
                return;
            }
        }
        if (mapDoubleClick(hit)) {
            scene.focus(hit);
        }
    }

    private boolean tryPlaceNode(double seconds, double now) {
        if (!canPlaceNode(seconds, now)) {
            return false;
        }
        changeNode(null, new Burn(seconds, draft == null ? OrbitVector.ZERO : draft.deltaV()));
        lastMapClick = null;
        return true;
    }

    private boolean canPlaceNode(double seconds, double now) {
        var selected = selectedView();
        return seconds >= now + OrbitalPlanner.NODE_LEAD_SECONDS && seconds <= now + ManeuverNode.MAX_LEAD_SECONDS
                && selected != null && selected.orbit() != null && armed == null && !awaitingServer && canAdd(seconds);
    }

    @Nullable
    private DoublePredicate snapAllowed(double now) {
        if (dragPath != null) {
            return canEdit(now) ? OrbitalMapDrag.window(burns, selectedBurn, now)::includes : null;
        }
        return mapPress == -1 && !hasShiftDown() ? seconds -> canPlaceNode(seconds, now) : null;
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
            menu.mouseDragged(x, y, button, dx, dy);
            return true;
        }
        if (panelScrolling && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && panelLayout != null) {
            scrollPanel(panelLayout.scrollAt(y));
            return true;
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
            double now = ClientOrbitalState.orbitSeconds(0);
            if (rotating) {
                scene.rotate(dx, dy);
            } else if (canEdit(now)) {
                if (draggingHandle != null) {
                    double sensitivity = hasShiftDown() ? 0.1 : hasControlDown() ? 10 : 2;
                    int axis = draggingHandle.axis();
                    double value = Math.clamp(component(selectedBurn, axis) + sensitivity * draggingHandle.motion(dx, dy),
                            -ManeuverNode.MAX_COMPONENT, ManeuverNode.MAX_COMPONENT);
                    changeComponent(axis, Math.round(value * 1000) / 1000.0);
                } else if (dragPath != null) {
                    moveNode(x, y, now);
                }
            }
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (menu != null) {
            menu.mouseReleased(x, y, button);
            return true;
        }
        if (panelScrolling && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            panelScrolling = false;
            return true;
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
            if (menu.isMouseOver(x, y)) {
                menu.mouseScrolled(x, y, horizontal, vertical);
            }
            return true;
        }
        if (x >= panelLeft && x < panelLeft + panelWidth && y >= PANEL_TOP && y < panelBottom()) {
            scrollPanel(panelScroll - (int) Math.round(24 * vertical));
            return true;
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
            menu.keyPressed(key, scanCode, modifiers);
            return true;
        }
        if (getFocused() instanceof EditBox && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            setFocused(null);
            refreshFields(ClientOrbitalState.orbitSeconds(0));
            return true;
        }
        if (!(getFocused() instanceof EditBox)) {
            if (OrbitalMapClient.isWarpKey(key, scanCode, true)) {
                if (fasterButton.active) {
                    sendWarpCommand("faster");
                }
                return true;
            }
            if (OrbitalMapClient.isWarpKey(key, scanCode, false)) {
                if (slowerButton.active) {
                    sendWarpCommand("slower");
                }
                return true;
            }
        }
        var previous = getFocused();
        boolean handled = super.keyPressed(key, scanCode, modifiers);
        if (getFocused() != previous && panelLayout != null) {
            panelLayout.revealFocused();
        }
        return handled;
    }

    private void focusBody() {
        var selected = selectedView();
        ResourceLocation body = target != null && target.body() != null ? target.body()
                : selected == null ? ClientOrbitalState.system().root().id() : selected.center();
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
        var targets = new HashSet<>(ships.keySet());
        targets.addAll(ClientRendezvous.localShips());
        targets.remove(selectedShip);
        targets.stream().sorted().forEach(id -> choices.add(new Contact(null, id)));
        int rowHeight = choices.stream().map(choice -> targetLabel(choice, panelWidth - 32))
                .mapToInt(label -> font.split(label, panelWidth - 32).size() * font.lineHeight + 6)
                .max().orElse(17);
        int desiredHeight = rowHeight * choices.size() + 8;
        int above = targetButton.getY() - PANEL_TOP;
        int below = panelBottom() - targetButton.getBottom();
        boolean opensUp = desiredHeight > below && above > below;
        int menuHeight = Math.min(desiredHeight, Math.max(1, opensUp ? above : below));
        int menuTop = opensUp ? targetButton.getY() - menuHeight : targetButton.getBottom();
        menu = addWidget(new TargetMenu(choices, menuTop, menuHeight, rowHeight));
        setFocused(menu);
        setDragging(false);
        clearMapPress();
        lastMapClick = null;
        panelScrolling = false;
    }

    private Component targetLabel(@Nullable Contact contact, int width) {
        if (contact == null) {
            return text("no_target");
        }
        return contact.ship() == null ? contact.label(shipNames) : text("vessel", ShipNameText.fit(shipNames.get(contact.ship()),
                font, width - font.width(text("vessel", ""))));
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
            if (selectedShip == null) {
                systemTarget = hit;
            } else {
                ClientRendezvous.select(selectedShip, hit);
            }
            selectedMarker = null;
            refresh(true);
        }
    }

    private void addPlannedNode(@Nullable ManeuverNode node) {
        if (node != null) {
            changeNode(null, OrbitalMapOrbits.maneuver(node));
        }
    }

    private void selectShip(@Nullable UUID id) {
        if (Objects.equals(id, selectedShip)) {
            return;
        }
        scene.stopCentering();
        selectedShip = id;
        draft = null;
        burns = List.of();
        selectedBurn = null;
        dragPath = null;
        draggingHandle = null;
        feedback = null;
        altitudeFeedback = null;
        removalFeedback = null;
        renameFeedback = null;
        removalConfirmationUntil = Long.MIN_VALUE;
        awaitingRemoval = false;
        remoteControlStatus = Status.HIDDEN;
        remoteQueryDelay = 0;
        selectedMarker = null;
        awaitingServer = false;
        lastForecast = Double.NEGATIVE_INFINITY;
    }

    private boolean selectedShipEquals(@Nullable UUID id) {
        return id != null && id.equals(selectedShip);
    }

    private boolean canAdd(double seconds) {
        var selected = selectedView();
        if (selected != null && selected.isLive() && livePlan == null) {
            return false;
        }
        return livePlan == null || burns.size() < MAX_NODES
                && burns.stream().noneMatch(burn -> Math.abs(burn.seconds() - seconds) < MIN_NODE_GAP);
    }

    private void cycleNode(int step) {
        int index = burns.indexOf(selectedBurn) + step;
        selectBurn(burns.get(index));
    }

    private void selectBurn(Burn burn) {
        selectBurn(burn, ClientOrbitalState.orbitSeconds(0));
    }

    private void selectBurn(Burn burn, double now) {
        boolean changed = !burn.equals(selectedBurn);
        if (changed) {
            if (getFocused() instanceof EditBox) {
                setFocused(null);
            }
            selectedBurn = burn;
            selectedMarker = null;
            altitudeFeedback = null;
        }
        refresh(changed, now);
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
            livePlan.setBurns(updated, old, next);
            if (old != null && next == null) {
                ClientManeuver.nodeDeleted(selectedShip, old);
            }
        }
        selectedMarker = null;
        feedback = null;
        altitudeFeedback = null;
        refresh(true);
    }

    private void startMovingNode(double now) {
        var ship = selectedView();
        var conic = new OrbitalMapOrbits(ClientOrbitalState.system(), ship.orbit());
        dragPath = OrbitalMapDrag.start(conic, ship.isLive(), pendingBurns(), selectedBurn, referenceNormal, now);
    }

    private void moveNode(double x, double y, double now) {
        var window = OrbitalMapDrag.window(burns, selectedBurn, now);
        double seconds = scene.snapDragAt(x, y, window::includes);
        if (!Double.isFinite(seconds)) {
            seconds = scene.orbitAt(x, y, window.earliest(), window.latest(), true);
        }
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
        return armed == null && burn.seconds() < now || livePlan != null && livePlan.completed(burn);
    }

    private List<Burn> pendingBurns() {
        return livePlan == null ? burns : livePlan.pendingBurns();
    }

    private void refreshFields(double now) {
        updatingFields = true;
        boolean visible = selectedBurn != null && selectedView() != null;
        boolean editable = canEdit(now);
        altitudeField.visible = setAltitudeButton.visible = circularizeButton.visible = visible;
        altitudeField.setEditable(editable);
        setAltitudeButton.active = circularizeButton.active = editable;
        for (int axis = 0; axis < fields.length; axis++) {
            var field = fields[axis];
            field.visible = visible;
            field.setEditable(editable);
            if (visible && (!field.isFocused() || !editable)) {
                String value = BigDecimal.valueOf(component(selectedBurn, axis)).stripTrailingZeros().toPlainString();
                if (!field.getValue().equals(value)) {
                    field.setValue(value);
                    field.moveCursorToStart(false);
                }
                field.setTextColor(WHITE);
            }
            field.setTooltip(visible && font.width(field.getValue()) > field.getInnerWidth()
                    ? Tooltip.create(Component.literal(field.getValue())) : null);
        }
        updatingFields = false;
    }

    private void editComponent(int axis, String input) {
        if (updatingFields || !canEdit(ClientOrbitalState.orbitSeconds(0))) {
            return;
        }
        double value = parseDecimal(input);
        boolean valid = Math.abs(value) <= ManeuverNode.MAX_COMPONENT;
        fields[axis].setTextColor(valid ? WHITE : RED);
        if (valid) {
            changeComponent(axis, value);
        }
    }

    private void planAltitude(boolean circularize) {
        if (!canEdit(ClientOrbitalState.orbitSeconds(0))) {
            return;
        }
        double altitudeKm = parseDecimal(altitudeField.getValue());
        if (!circularize && !Double.isFinite(altitudeKm)) {
            altitudeFeedback = text("altitude_invalid");
            return;
        }

        var node = predictedNode(forecast, selectedBurn);
        if (node == null) {
            altitudeFeedback = text("node_unreachable");
            return;
        }
        var before = (OrbitalMapOrbits) node.before();
        double seconds = selectedBurn.seconds();
        double mu = before.body().gravitationalParameter();
        double soi = before.system().sphereOfInfluence(before.center());
        var plan = circularize ? OrbitalPlanner.circularize(before, seconds, mu, soi)
                : OrbitalPlanner.targetApsis(before, seconds, before.surfaceRadius() + altitudeKm * 1_000, mu, soi);
        if (plan.failure() != null) {
            altitudeFeedback = switch (plan.failure()) {
                case BELOW_SURFACE -> text("altitude_below_surface");
                case OUTSIDE_SOI -> text("altitude_outside_soi");
                case DELTA_V_LIMIT -> text("planning_delta_v_limit");
                case UNREACHABLE -> text("altitude_unreachable");
            };
            return;
        }

        altitudeFeedback = null;
        changeNode(selectedBurn, plan.burn());
    }

    private static double parseDecimal(String input) {
        try {
            return Double.parseDouble(input.replace(',', '.'));
        } catch (NumberFormatException ignored) {
            return Double.NaN;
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
        altitudeFeedback = null;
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

    private boolean confirmingRemoval() {
        return minecraft.level != null && minecraft.level.getGameTime() < removalConfirmationUntil;
    }

    private void requestShipRemoval() {
        if (selectedShip != null && removeShipButton.active) {
            awaitingRemoval = true;
            OrbitalNetworking.requestShipRemoval(selectedShip, confirmingRemoval());
            refresh(false);
        }
    }

    private void openShipRename() {
        if (renameShipButton.visible && selectedShip != null) {
            renameFeedback = null;
            minecraft.setScreen(new ShipRenameScreen(this, selectedShip, shipNames.customName(selectedShip)));
        }
    }

    void receiveRename(Component message) {
        renameFeedback = message;
    }

    void receiveRemoval(UUID id, boolean confirming, Component message) {
        if (!selectedShipEquals(id) || minecraft.level == null) {
            return;
        }
        awaitingRemoval = false;
        removalConfirmationUntil = confirming ? minecraft.level.getGameTime() + 60 : Long.MIN_VALUE;
        removalFeedback = message;
        refresh(false);
    }

    private void refreshRemoteControlButton(@Nullable OrbitalMapShip selected) {
        boolean canQuery = selected != null && RemoteControlClient.supported();
        if (canQuery && remoteQueryDelay == 0) {
            RemoteControlNetworking.request(selectedShip, false);
            remoteQueryDelay = 20;
        }
        remoteControlButton.visible = canQuery && remoteControlStatus != Status.HIDDEN;
        remoteControlButton.active = remoteControlStatus == Status.READY;
        remoteControlButton.setTooltip(Tooltip.create(remoteControlStatus.message()));
    }

    void receiveRemoteControlStatus(UUID id, Status status) {
        if (selectedShipEquals(id)) {
            remoteControlStatus = status;
            refreshRemoteControlButton(selectedView());
        }
    }

    private void beginRemoteControl() {
        if (remoteControlButton.visible && remoteControlButton.active && selectedShip != null) {
            RemoteControlNetworking.request(selectedShip, true);
            onClose();
        }
    }

    void receiveFuel(FuelTransferNetworking.Snapshot snapshot) {
        if (minecraft.player != null && minecraft.player.getVehicle() instanceof AssembledShipEntity ship
                && snapshot.shipId() == ship.getId() && selectedShipEquals(ship.getUUID())) {
            updateBudget(selectedView(), ClientOrbitalState.orbitSeconds(0));
        }
    }

    @Nullable
    private OrbitalMapShip selectedView() {
        return ships.get(selectedShip);
    }

    private @Nullable OrbitalMapScene.LandingImpact landingImpact(@Nullable UUID id, double now) {
        if (id == null || minecraft.level == null) return null;
        var dimension = minecraft.level.dimension().location();
        var planet = PlanetFlightProperties.clientIn(dimension);
        var system = ClientOrbitalState.system();
        var body = system.bodyInDimension(dimension);
        if (planet == null || body == null) return null;
        var entity = ClientShipNames.liveEntity(id);
        var report = entity == null ? null : entity.landingReport();
        return report == null ? null : OrbitalMapScene.LandingImpact.from(system, body.id(), planet.seaLevel(), report,
                now, minecraft.level.getGameTime());
    }

    @Nullable
    private AssembledShipEntity liveEntity(OrbitalMapShip selected) {
        return ClientShipNames.liveEntity(selected.sample().ship());
    }

    private List<UUID> sortedShips() {
        return ships.keySet().stream().filter(id -> !contactOnly.contains(id)).sorted().toList();
    }

    static Component bodyName(ResourceLocation id) {
        return Component.translatableWithFallback("map.blockspaceprogram.body." + id.getPath(), id.toString());
    }

    static Component text(String key, Object... args) {
        return Component.translatable("map.blockspaceprogram." + key, args);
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


    private record PanelText(FormattedCharSequence text, int x, int y, int color) {}
    private record PanelSection(int y, @Nullable OrbitalMapIcon icon, int color) {}
    private record PanelControl(AbstractWidget widget, int y) {}
    private record PanelTooltip(Rect bounds, Component text) {}

    private final class PanelLayout {
        private final List<PanelText> lines = new ArrayList<>();
        private final List<PanelSection> sections = new ArrayList<>();
        private final List<PanelControl> controls = new ArrayList<>();
        private final List<PanelTooltip> tooltips = new ArrayList<>();
        private int y = PANEL_BODY_TOP;

        int left() {
            return panelLeft + PANEL_PADDING;
        }

        int contentWidth() {
            return panelWidth - 2 * PANEL_PADDING;
        }

        int wrap(Component text, int x, int top, int width, int color) {
            int lineY = top;
            for (var line : font.split(text, width)) {
                lines.add(new PanelText(line, x, lineY, color));
                lineY += font.lineHeight + 2;
            }
            return lineY - top;
        }

        void line(Component text, int color) {
            y += wrap(text, left(), y, contentWidth(), color);
        }

        void shipLine(UUID id, int color, Function<String, Component> line) {
            var label = shipNames.get(id);
            int available = contentWidth() - font.width(line.apply(""));
            int top = y;
            line(line.apply(ShipNameText.fit(label, font, available)), color);
            tooltips.add(new PanelTooltip(Rect.at(left(), top, contentWidth(), y - top),
                    ShipNameText.tooltip(id, line.apply(label.text()))));
        }

        void pair(Component first, Component second) {
            int half = (contentWidth() - PANEL_GAP) / 2;
            int firstHeight = wrap(first, left(), y, half, WHITE);
            int secondHeight = wrap(second, left() + half + PANEL_GAP, y, half, WHITE);
            y += Math.max(firstHeight, secondHeight);
        }

        void section(String title, OrbitalMapIcon icon, int color, AbstractWidget... widgets) {
            y += PANEL_GAP + 1;
            int right = widgets[0].visible ? widgets[0].getX() - 3 : left() + contentWidth();
            var label = heading(title);
            if (font.width(label) > right - left()) label = text(title);
            boolean showIcon = font.width(label) + 13 <= right - left();
            sections.add(new PanelSection(y, showIcon ? icon : null, color));
            int x = left() + (showIcon ? 13 : 0);
            int headingHeight = wrap(label, x, y + 5, right - x, color);
            controls(Math.max(BUTTON_HEIGHT, headingHeight + 5) + 4, widgets);
        }

        void controls(int height, AbstractWidget... widgets) {
            for (var widget : widgets) {
                if (widget.visible) {
                    controls.add(new PanelControl(widget, y));
                }
            }
            y += height;
        }

        int maxScroll() {
            return Math.max(0, y + 4 - panelBottom());
        }

        void positionWidgets() {
            for (var control : controls) {
                int top = control.y() - panelScroll;
                var widget = control.widget();
                widget.setY(top >= PANEL_BODY_TOP && top + widget.getHeight() <= panelBottom() ? top : -widget.getHeight());
            }
        }

        void revealFocused() {
            for (var control : controls) {
                if (control.widget() == getFocused()) {
                    int top = control.y() - panelScroll;
                    int bottom = top + control.widget().getHeight();
                    setPanelScroll(panelScroll + Math.min(0, top - PANEL_BODY_TOP) + Math.max(0, bottom - panelBottom()));
                    return;
                }
            }
        }

        boolean onScrollbar(double x, double y) {
            return maxScroll() > 0 && x >= panelLeft + panelWidth - 6 && x < panelLeft + panelWidth
                    && y >= PANEL_BODY_TOP && y < panelBottom();
        }

        int thumbHeight() {
            int viewHeight = panelBottom() - PANEL_BODY_TOP;
            return Math.min(viewHeight, Math.max(12, viewHeight * viewHeight / (viewHeight + maxScroll())));
        }

        int scrollAt(double mouseY) {
            int travel = Math.max(1, panelBottom() - PANEL_BODY_TOP - thumbHeight());
            return (int) Math.round((mouseY - PANEL_BODY_TOP - thumbHeight() / 2.0) * maxScroll() / travel);
        }

        // Use spare panel space only. The legend never pushes a control below the fold.
        private void drawLegend(GuiGraphics graphics) {
            int rowHeight = font.lineHeight + 5;
            int top = panelBottom() - 8 - LEGEND.size() * rowHeight - 19;
            if (top < y + PANEL_GAP || selectedBurn != null) return;
            int left = left();
            graphics.hLine(left, left + contentWidth() - 1, top, BORDER);
            graphics.drawString(font, heading("legend"), left, top + 5, MUTED, false);
            int row = top + 19;
            for (var kind : LEGEND) {
                int color = OrbitalMapScene.markerColor(kind);
                OrbitalMapScene.Frame.drawMarker(graphics, kind.name(), color, left + 4, row + 4, 2);
                var abbreviation = OrbitalMapScene.markerLabel(kind);
                if (abbreviation != null) graphics.drawString(font, abbreviation, left + 13, row, color, false);
                graphics.drawString(font, legendName(kind), left + 40, row, WHITE, false);
                row += rowHeight;
            }
        }

        void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.enableScissor(panelLeft + 1, PANEL_BODY_TOP, panelLeft + panelWidth - 1, panelBottom());
            for (var section : sections) {
                drawSection(graphics, section.y() - panelScroll, section.icon(), section.color());
            }
            for (var line : lines) {
                graphics.drawString(font, line.text(), line.x(), line.y() - panelScroll, line.color(), false);
            }
            for (var control : controls) {
                var widget = control.widget();
                if (widget.getY() >= PANEL_BODY_TOP) {
                    widget.render(graphics, mouseX, mouseY, partialTick);
                    if (widget instanceof EditBox) {
                        graphics.renderOutline(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(),
                                widget.isFocused() ? SHIP : BORDER);
                    }
                }
            }
            drawLegend(graphics);
            graphics.disableScissor();

            if (mouseY >= PANEL_BODY_TOP && mouseY < panelBottom()) {
                for (var tooltip : tooltips) {
                    if (tooltip.bounds().contains(mouseX, mouseY + panelScroll)) {
                        setTooltipForNextRenderPass(tooltip.text());
                        break;
                    }
                }
            }

            int maxScroll = maxScroll();
            if (maxScroll > 0) {
                int right = panelLeft + panelWidth;
                int thumbHeight = thumbHeight();
                int travel = panelBottom() - PANEL_BODY_TOP - thumbHeight;
                int thumbTop = PANEL_BODY_TOP + (int) (travel * (panelScroll / (double) maxScroll));
                graphics.fill(right - 5, PANEL_BODY_TOP, right - 1, panelBottom(), 0xff0a1421);
                graphics.fill(right - 4, thumbTop, right - 2, thumbTop + thumbHeight,
                        panelScrolling || onScrollbar(mouseX, mouseY) ? SHIP : 0xff52758f);
            }
        }
    }

    private final class MapButton extends Button {
        @Nullable private final OrbitalMapIcon icon;

        MapButton(Builder builder) {
            this(builder, null);
        }

        MapButton(Builder builder, @Nullable OrbitalMapIcon icon) {
            super(builder);
            this.icon = icon;
        }

        private boolean currentView() {
            var focus = scene.focus();
            if (focus == null) return icon == OrbitalMapIcon.SYSTEM;
            return icon == (focus.body() == null ? OrbitalMapIcon.SHIP : OrbitalMapIcon.PLANET);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hover = active && isHoveredOrFocused();
            boolean selected = active && currentView();
            boolean danger = this == removeShipButton || this == clearButton || this == cancelButton;
            int accent = danger ? RED : this == targetButton ? TARGET : this == executeButton ? PLAN : SHIP;
            int border = !active ? 0xff1e3144 : hover || selected ? accent : 0xff36536b;
            int top = !active ? 0xff112031 : hover ? 0xff2a5068 : selected ? 0xff1b4255 : 0xff20394f;
            int bottom = !active ? 0xff0d1928 : hover ? HOVER : selected ? 0xff113447 : 0xff13263a;
            graphics.fill(getX(), getY(), getRight(), getBottom(), border);
            graphics.fillGradient(getX() + 1, getY() + 1, getRight() - 1, getBottom() - 1, top, bottom);
            if (selected) graphics.fill(getX(), getBottom() - 2, getRight(), getBottom(), accent);
            int color = !active ? 0xff788fa6 : hover ? 0xffffffff : selected || danger ? accent : WHITE;
            int textWidth = font.width(getMessage());
            if (textWidth > getWidth() - 6) {
                // At large GUI scales, fit the full caption using a whole number of pixels per font texel.
                double pixels = minecraft.getWindow().getGuiScale();
                float scale = (float) (Math.floor(pixels * (getWidth() - 4) / textWidth) / pixels);
                if (scale < 0.66f) {
                    renderScrollingString(graphics, font, 3, color);
                    return;
                }
                graphics.pose().pushPose();
                graphics.pose().translate(getX() + (getWidth() - textWidth * scale) / 2,
                        getY() + (getHeight() - font.lineHeight * scale) / 2 + 1, 0);
                graphics.pose().scale(scale, scale, 1);
                graphics.drawString(font, getMessage(), 0, 0, color, false);
                graphics.pose().popPose();
                return;
            }
            boolean showIcon = icon != null && getWidth() >= textWidth + 20;
            int x = getX() + (getWidth() - textWidth - (showIcon ? 14 : 0)) / 2;
            if (showIcon) {
                icon.draw(graphics, x, getY() + 4, active ? accent : color);
                x += 14;
            }
            graphics.drawString(font, getMessage(), x, getY() + 5, color, false);
        }
    }

    private final class NodeRow extends Button {
        private final int index;
        private List<FormattedCharSequence> lines = List.of();
        private int color;

        NodeRow(int index) {
            super(panelLeft + PANEL_PADDING, 0, panelWidth - 2 * PANEL_PADDING, 14, Component.empty(),
                    button -> selectBurn(burns.get(index)), DEFAULT_NARRATION);
            this.index = index;
        }

        void update(Burn burn, @Nullable OrbitalMapNodeMarker marker, double now) {
            double delta = burn.seconds() - now;
            var time = duration(Math.abs(delta));
            var amount = number(burn.deltaV().length(), 2);
            setMessage(marker != null && delta >= 0 ? text("node_row_at_marker", index + 1, marker.label(), time, amount)
                    : text(delta >= 0 ? "node_row" : "node_row_elapsed", index + 1, time, amount));
            lines = font.split(getMessage(), getWidth() - 8);
            setHeight(lines.size() * (font.lineHeight + 2) + 3);
            color = isExpired(burn, now) ? OrbitalMapScene.EXPIRED : PLAN;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (burns.get(index).equals(selectedBurn)) {
                graphics.fill(getX(), getY(), getRight(), getBottom(), 0xff3c3229);
                graphics.fill(getX(), getY(), getX() + 2, getBottom(), color);
            } else if (isHoveredOrFocused()) {
                graphics.fill(getX(), getY(), getRight(), getBottom(), HOVER);
            }
            int y = getY() + 2;
            for (var line : lines) {
                graphics.drawString(font, line, getX() + 5, y, color, false);
                y += font.lineHeight + 2;
            }
        }
    }

    private final class TargetMenu extends ObjectSelectionList<TargetMenu.Choice> {
        TargetMenu(List<Contact> choices, int top, int height, int rowHeight) {
            super(OrbitalMapScreen.this.minecraft, panelWidth - 12, height, top, rowHeight);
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
            graphics.fill(getX(), getY(), getRight(), getBottom(), PANEL);
            graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), BORDER);
        }

        @Override
        protected void renderSelection(GuiGraphics graphics, int top, int width, int height, int outerColor, int innerColor) {
            super.renderSelection(graphics, top, width, height, TARGET, 0xff392b40);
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

            Choice(@Nullable Contact contact) {
                this.contact = contact;
            }

            void choose() {
                setTarget(contact);
                closeTargetMenu();
            }

            @Override
            public Component getNarration() {
                return targetLabel(contact, Integer.MAX_VALUE);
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
                    graphics.fill(left, top, left + width, top + height, HOVER);
                    if (contact != null && contact.ship() != null) {
                        setTooltipForNextRenderPass(ShipNameText.tooltip(contact.ship(), contact.label(shipNames)));
                    }
                }
                int y = top + 3;
                for (var line : font.split(targetLabel(contact, width - 6), width - 6)) {
                    graphics.drawString(font, line, left + 3, y, WHITE);
                    y += font.lineHeight;
                }
            }
        }
    }
}
