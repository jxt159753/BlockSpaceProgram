package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.ParachuteDeployment.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightModeSelect.Category;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import org.jetbrains.annotations.Nullable;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipFlightClient {
    private static int flightChatBottom = Integer.MAX_VALUE;
    private static @Nullable AssembledShipEntity buttonShip;
    private static int pendingStages;
    private static boolean cutoffPressed;
    private static boolean cutoffHeld;
    private static final KeyMapping ROLL_LEFT_KEY = key("roll_left", GLFW.GLFW_KEY_Z);
    private static final KeyMapping ROLL_RIGHT_KEY = key("roll_right", GLFW.GLFW_KEY_C);
    private static final KeyMapping THROTTLE_UP_KEY = key("throttle_up", GLFW.GLFW_KEY_R);
    private static final KeyMapping THROTTLE_DOWN_KEY = key("throttle_down", GLFW.GLFW_KEY_V);
    private static final KeyMapping CUTOFF_KEY = key("cutoff", GLFW.GLFW_KEY_X);
    private static final KeyMapping TOGGLE_ENGINES_KEY = new KeyMapping("key.blockspaceprogram.toggle_engines",
            FlightKeyContext.PILOT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, "key.categories.blockspaceprogram");
    private static final KeyMapping ATTITUDE_KEY = key("cycle_attitude", GLFW.GLFW_KEY_J);
    private static final KeyMapping HUD_DETAIL_KEY = new KeyMapping("key.blockspaceprogram.cycle_hud_detail",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F6, "key.categories.blockspaceprogram");
    private static final KeyMapping TARGET_KEY = key("cycle_target", GLFW.GLFW_KEY_RIGHT_BRACKET);
    private static final KeyMapping ALIGN_MANEUVER_KEY = new KeyMapping("key.blockspaceprogram.align_maneuver",
            FlightKeyContext.PILOT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F7, "key.categories.blockspaceprogram");
    private static final KeyMapping THROTTLE_MODE_KEY = key("cycle_throttle", GLFW.GLFW_KEY_K);
    private static final KeyMapping TRANSLATE_LEFT_KEY = key("translate_left", GLFW.GLFW_KEY_LEFT);
    private static final KeyMapping TRANSLATE_RIGHT_KEY = key("translate_right", GLFW.GLFW_KEY_RIGHT);
    private static final KeyMapping TRANSLATE_UP_KEY = key("translate_up", GLFW.GLFW_KEY_UP);
    private static final KeyMapping TRANSLATE_DOWN_KEY = key("translate_down", GLFW.GLFW_KEY_DOWN);
    private static final KeyMapping TRANSLATE_FORWARD_KEY = key("translate_forward", GLFW.GLFW_KEY_PAGE_UP);
    private static final KeyMapping TRANSLATE_BACK_KEY = key("translate_back", GLFW.GLFW_KEY_PAGE_DOWN);
    private static final KeyMapping TOGGLE_RCS_KEY = key("toggle_rcs", GLFW.GLFW_KEY_O);
    private static final KeyMapping LANDING_LEGS_KEY = new KeyMapping("key.blockspaceprogram.toggle_landing_legs",
            FlightKeyContext.PILOT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, "key.categories.blockspaceprogram");
    private static final KeyMapping SOLAR_PANELS_KEY = new KeyMapping("key.blockspaceprogram.toggle_solar_panels",
            FlightKeyContext.PILOT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F9, "key.categories.blockspaceprogram");

    private static KeyMapping key(String name, int keyCode) {
        return new KeyMapping("key.blockspaceprogram." + name, InputConstants.Type.KEYSYM, keyCode, "key.categories.blockspaceprogram");
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(ROLL_LEFT_KEY);
        event.register(ROLL_RIGHT_KEY);
        event.register(THROTTLE_UP_KEY);
        event.register(THROTTLE_DOWN_KEY);
        event.register(CUTOFF_KEY);
        event.register(TOGGLE_ENGINES_KEY);
        event.register(ATTITUDE_KEY);
        event.register(HUD_DETAIL_KEY);
        event.register(TARGET_KEY);
        event.register(ALIGN_MANEUVER_KEY);
        event.register(THROTTLE_MODE_KEY);
        event.register(TRANSLATE_LEFT_KEY);
        event.register(TRANSLATE_RIGHT_KEY);
        event.register(TRANSLATE_UP_KEY);
        event.register(TRANSLATE_DOWN_KEY);
        event.register(TRANSLATE_FORWARD_KEY);
        event.register(TRANSLATE_BACK_KEY);
        event.register(TOGGLE_RCS_KEY);
        event.register(LANDING_LEGS_KEY);
        event.register(SOLAR_PANELS_KEY);
        if (ModList.get().isLoaded("sable")) {
            SableShipCamera.register(event);
            NeoForge.EVENT_BUS.addListener(SableCabinMovement::afterTravel);
        }
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(BlockSpaceProgram.FLIGHT_TERMINAL_MENU.get(), FlightTerminalScreen::new);
    }

    @SubscribeEvent
    public static void sendInput(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        int hudPresses = consumePresses(HUD_DETAIL_KEY);
        if (hudPresses > 0) {
            cycleHudDetail(game, hudPresses);
        }
        int upPresses = consumePresses(THROTTLE_UP_KEY);
        int downPresses = consumePresses(THROTTLE_DOWN_KEY);
        boolean toggleEngines = TOGGLE_ENGINES_KEY.consumeClick();
        boolean toggleRcs = TOGGLE_RCS_KEY.consumeClick();
        boolean toggleLandingLegs = LANDING_LEGS_KEY.consumeClick();
        boolean toggleSolarPanels = SOLAR_PANELS_KEY.consumeClick();
        boolean alignManeuver = ALIGN_MANEUVER_KEY.consumeClick();
        int cycleTarget = consumePresses(TARGET_KEY);
        if (!FlightKeyContext.PILOT.isActive()) {
            TOGGLE_ENGINES_KEY.setDown(false);
            LANDING_LEGS_KEY.setDown(false);
            SOLAR_PANELS_KEY.setDown(false);
            ALIGN_MANEUVER_KEY.setDown(false);
            toggleEngines = false;
            toggleSolarPanels = false;
            alignManeuver = false;
        }
        if (LiveShipHandoff.proxyActive()) {
            if (!flightButtonsAvailable(game)) {
                clearFlightButtons();
            }
            FlightAcceleration.tick(null);
            return;
        }
        if (game.player == null || !(game.player.getVehicle() instanceof AssembledShipEntity ship) || !ship.isFlyingShip()) {
            clearFlightButtons();
            ClientManeuver.tick(game, null);
            ClientRendezvous.tick(game, null, 0);
            FlightAcceleration.tick(null);
            FuelTransferClient.clearReading();
            FlightStagingReadouts.clear();
            return;
        }
        if (ModList.get().isLoaded("sable") && ShipClientConfig.FLIGHT_INSTRUMENTS.getAsBoolean()) {
            FlightAcceleration.tick(ship);
        } else {
            FlightAcceleration.tick(null);
        }
        boolean pilot = ship.isPilot(game.player);
        ClientManeuver.tick(game, pilot ? ship : null);
        ClientRendezvous.tick(game, ship, cycleTarget);
        if (buttonShip != ship || !pilot || !flightButtonsAvailable(game)) {
            clearFlightButtons();
        }
        var options = game.options;
        int keys = 0;
        int stages = 0;
        boolean cutoff = false;
        if (game.screen == null) {
            keys = flag(options.keyUp, PITCH_UP) | flag(options.keyDown, PITCH_DOWN)
                    | flag(options.keyLeft, YAW_LEFT) | flag(options.keyRight, YAW_RIGHT)
                    | flag(ROLL_LEFT_KEY, ROLL_LEFT) | flag(ROLL_RIGHT_KEY, ROLL_RIGHT)
                    | flag(THROTTLE_UP_KEY, THROTTLE_UP) | flag(THROTTLE_DOWN_KEY, THROTTLE_DOWN)
                    | (cutoffHeld ? flag(CUTOFF_KEY, CUTOFF) : 0)
                    | (toggleEngines ? TOGGLE_ENGINES : 0) | flag(TOGGLE_ENGINES_KEY, TOGGLE_ENGINES)
                    | (alignManeuver ? ALIGN_MANEUVER : 0) | flag(ALIGN_MANEUVER_KEY, ALIGN_MANEUVER)
                    | flag(TRANSLATE_LEFT_KEY, TRANSLATE_LEFT) | flag(TRANSLATE_RIGHT_KEY, TRANSLATE_RIGHT)
                    | flag(TRANSLATE_UP_KEY, TRANSLATE_UP) | flag(TRANSLATE_DOWN_KEY, TRANSLATE_DOWN)
                    | flag(TRANSLATE_FORWARD_KEY, TRANSLATE_FORWARD) | flag(TRANSLATE_BACK_KEY, TRANSLATE_BACK)
                    | (toggleRcs ? TOGGLE_RCS : 0) | flag(TOGGLE_RCS_KEY, TOGGLE_RCS)
                    | (toggleLandingLegs ? TOGGLE_LANDING_LEGS : 0) | flag(LANDING_LEGS_KEY, TOGGLE_LANDING_LEGS)
                    | (toggleSolarPanels ? TOGGLE_SOLAR_PANELS : 0) | flag(SOLAR_PANELS_KEY, TOGGLE_SOLAR_PANELS);
            stages = pendingStages;
            cutoff = cutoffPressed;
            pendingStages = 0;
            cutoffPressed = false;
        } else {
            upPresses = 0;
            downPresses = 0;
        }
        FlightInputPackets.send(keys, upPresses, downPresses, cutoff, stages,
                packetKeys -> PacketDistributor.sendToServer(new ShipFlightInput(ship.getId(), packetKeys)));
    }

    private static void cycleHudDetail(Minecraft game, int presses) {
        if (game.player == null || game.screen != null || game.getOverlay() != null || game.options.hideGui
                || !ModList.get().isLoaded("sable") || !ShipClientConfig.FLIGHT_INSTRUMENTS.getAsBoolean()) {
            return;
        }
        if (!LiveShipHandoff.proxyActive()
                && !(game.player.getVehicle() instanceof AssembledShipEntity ship && ship.isFlyingShip())) {
            return;
        }
        var detail = ShipClientConfig.HUD_DETAIL.get().advance(presses);
        ShipClientConfig.HUD_DETAIL.set(detail);
        ShipClientConfig.HUD_DETAIL.save();
        game.gui.setOverlayMessage(Component.translatable("flight.blockspaceprogram.hud_detail", detail.getTranslatedName()), false);
    }

    @SubscribeEvent
    public static void discardRepeatedClicks(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_REPEAT || Minecraft.getInstance().screen != null) {
            return;
        }
        // Minecraft also records OS key repeats as clicks.
        var key = InputConstants.getKey(event.getKey(), event.getScanCode());
        if (THROTTLE_UP_KEY.isActiveAndMatches(key)) {
            THROTTLE_UP_KEY.consumeClick();
        }
        if (THROTTLE_DOWN_KEY.isActiveAndMatches(key)) {
            THROTTLE_DOWN_KEY.consumeClick();
        }
        if (TARGET_KEY.isActiveAndMatches(key)) {
            TARGET_KEY.consumeClick();
        }
        if (HUD_DETAIL_KEY.isActiveAndMatches(key)) {
            HUD_DETAIL_KEY.consumeClick();
        }
        if (SOLAR_PANELS_KEY.isActiveAndMatches(key)) {
            SOLAR_PANELS_KEY.consumeClick();
        }
    }

    @SubscribeEvent
    public static void openKeyboardModeWheel(InputEvent.Key event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            openModeWheel(InputConstants.getKey(event.getKey(), event.getScanCode()));
        }
    }

    @SubscribeEvent
    public static void openMouseModeWheel(InputEvent.MouseButton.Post event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            openModeWheel(InputConstants.Type.MOUSE.getOrCreate(event.getButton()));
        }
    }

    private static void openModeWheel(InputConstants.Key key) {
        var game = Minecraft.getInstance();
        if (game.screen != null || game.getOverlay() != null || !game.isWindowActive() || LiveShipHandoff.proxyActive()
                || game.player == null || !(game.player.getVehicle() instanceof AssembledShipEntity ship)
                || !ship.isFlyingShip() || !ship.isPilot(game.player)) {
            return;
        }
        if (ATTITUDE_KEY.isActiveAndMatches(key)) {
            game.setScreen(new ShipFlightModeWheel(ship, ATTITUDE_KEY, Category.ATTITUDE));
        } else if (THROTTLE_MODE_KEY.isActiveAndMatches(key)) {
            game.setScreen(new ShipFlightModeWheel(ship, THROTTLE_MODE_KEY, Category.THROTTLE));
        } else {
            return;
        }
        if (game.screen instanceof ShipFlightModeWheel) {
            PacketDistributor.sendToServer(new ShipFlightInput(ship.getId(), 0));
        }
    }

    public static void closeModeWheel(UUID ship) {
        if (Minecraft.getInstance().screen instanceof ShipFlightModeWheel wheel && wheel.shipId().equals(ship)) {
            wheel.onClose();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void keyboardFlightButton(InputEvent.Key event) {
        flightButton(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mouseFlightButton(InputEvent.MouseButton.Pre event) {
        flightButton(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
    }

    private static void flightButton(InputConstants.Key key, int action) {
        if (action == GLFW.GLFW_RELEASE && key.equals(CUTOFF_KEY.getKey())) {
            cutoffHeld = false;
        }
        var game = Minecraft.getInstance();
        if (action != GLFW.GLFW_PRESS || !flightButtonsAvailable(game)) {
            return;
        }
        var jump = game.options.keyJump;
        if (LiveShipHandoff.proxyActive()) {
            // The transparent loading screen disables the vanilla in-game key context.
            if (LiveShipHandoff.canBufferStage() && key != InputConstants.UNKNOWN && key.equals(jump.getKey())
                    && jump.getKeyModifier().isActive(jump.getKeyConflictContext())) {
                pendingStages++;
            }
            return;
        }
        boolean stage = jump.isActiveAndMatches(key);
        boolean cutoff = CUTOFF_KEY.isActiveAndMatches(key);
        if ((!stage && !cutoff) || game.screen != null || game.player == null
                || !(game.player.getVehicle() instanceof AssembledShipEntity ship)
                || !ship.isFlyingShip() || !ship.isPilot(game.player)) {
            return;
        }
        if (buttonShip != ship) {
            clearFlightButtons();
            buttonShip = ship;
        }
        if (stage) {
            pendingStages++;
        }
        if (cutoff) {
            cutoffPressed = true;
            cutoffHeld = true;
        }
    }

    private static boolean flightButtonsAvailable(Minecraft game) {
        return game.getOverlay() == null && game.isWindowActive()
                && (game.screen == null || LiveShipHandoff.transparent(game.screen));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void clearButtonsOnScreenOpen(ScreenEvent.Opening event) {
        if (event.getNewScreen() != null && !LiveShipHandoff.transparent(event.getNewScreen())) {
            clearFlightButtons();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void clearButtonsOnMountChange(EntityMountEvent event) {
        if (event.getLevel().isClientSide() && event.getEntityMounting() == Minecraft.getInstance().player
                && (!(event.getEntityBeingMounted() instanceof AssembledShipEntity ship)
                        || !LiveShipHandoff.hides(ship.getUUID()))) {
            clearFlightButtons();
        }
    }

    static void handoffStarting(AssembledShipEntity source, boolean pilot) {
        if (!pilot || buttonShip != source) {
            clearFlightButtons();
        }
        buttonShip = null;
    }

    static void handoffReady(AssembledShipEntity ship) {
        buttonShip = ship;
    }

    static void clearFlightButtons() {
        buttonShip = null;
        pendingStages = 0;
        cutoffPressed = false;
        cutoffHeld = false;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        clearFlightButtons();
        ClientRendezvous.disconnect();
        FuelTransferClient.disconnect();
        FlightStagingReadouts.clear();
    }

    private static int flag(KeyMapping mapping, int key) {
        return mapping.isDown() ? key : 0;
    }

    private static int consumePresses(KeyMapping mapping) {
        int presses = 0;
        while (mapping.consumeClick()) {
            presses++;
        }
        return presses;
    }

    @SubscribeEvent
    public static void renderLandingEquipment(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && ModList.get().isLoaded("sable")) {
            LandingMarkers.render(event);
            SableParachuteRenderer.render(event);
            SableLandingLegRenderer.render(event);
            SableSolarPanelRenderer.renderDebris(event);
        }
    }

    @SubscribeEvent
    public static void beginLandingEquipmentFrame(RenderFrameEvent.Pre event) {
        flightChatBottom = Integer.MAX_VALUE;
        if (ModList.get().isLoaded("sable")) {
            boolean paused = Minecraft.getInstance().isPaused();
            SableParachuteRenderer.beginFrame(paused);
            SableLandingLegRenderer.beginFrame(paused);
            SableSolarPanelRenderer.beginFrame(paused);
        }
    }

    @SubscribeEvent
    public static void removeLandingEquipment(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof AssembledShipEntity ship
                && ModList.get().isLoaded("sable")) {
            SableParachuteRenderer.remove(ship);
            SableLandingLegRenderer.remove(ship);
            SableGridFinRenderer.remove(ship);
            SableSolarPanelRenderer.remove(ship);
        }
    }

    @SubscribeEvent
    public static void unloadLevel(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && ModList.get().isLoaded("sable")) {
            SableParachuteRenderer.clear();
            SableLandingLegRenderer.clear();
            SableGridFinRenderer.clear();
            SableSolarPanelRenderer.clear();
            SableShipRendering.unloadLevel(level);
        }
    }

    @SubscribeEvent
    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "flight_status"),
                (graphics, tick) -> renderHud(graphics, Minecraft.getInstance(), tick.getGameTimeDeltaPartialTick(false)));
        event.registerBelow(VanillaGuiLayers.SELECTED_ITEM_NAME,
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "flight_instruments"),
                (graphics, tick) -> renderInstruments(graphics, Minecraft.getInstance(), tick.getGameTimeDeltaPartialTick(false)));
    }

    private static void renderHud(GuiGraphics graphics, Minecraft game, float partialTick) {
        if (game.options.hideGui || game.player == null || ShipClientConfig.FLIGHT_INSTRUMENTS.getAsBoolean()) {
            return;
        }
        Hud hud = LiveShipHandoff.legacyHud(partialTick);
        if (hud == null && game.player.getVehicle() instanceof AssembledShipEntity ship && ship.isFlyingShip()) {
            hud = Hud.capture(ship, game.level, partialTick);
        }
        if (hud != null) {
            int row = graphics.guiHeight() - 85;
            for (var line : hud.lines()) {
                graphics.drawCenteredString(game.font, line, graphics.guiWidth() / 2, row, 0xFFFFFF);
                row -= 12;
            }
        }
    }

    private static void renderInstruments(GuiGraphics graphics, Minecraft game, float partialTick) {
        if (game.options.hideGui || game.player == null || game.level == null
                || !ShipClientConfig.FLIGHT_INSTRUMENTS.getAsBoolean() || !ModList.get().isLoaded("sable")) {
            return;
        }
        var hud = LiveShipHandoff.hud(partialTick);
        if (hud == null && game.player.getVehicle() instanceof AssembledShipEntity ship && ship.isFlyingShip()) {
            FuelTransferClient.requestReading(ship);
            hud = FlightInstrumentSnapshot.capture(ship, game.level, ship.isPilot(game.player), partialTick);
        }
        if (hud != null) {
            int subtitleRows = game.options.showSubtitles().get() ? Math.max(1, game.gui.subtitleOverlay.audibleSubtitles.size()) : 0;
            int usableHeight = graphics.guiHeight();
            if (game.screen instanceof ChatScreen) {
                usableHeight -= FlightInstrumentLayout.CHAT_INPUT_HEIGHT;
            }
            int chatHeight = (int) Math.ceil(ChatComponent.getHeight(game.options.chatHeightUnfocused().get())
                    * game.gui.getChat().getScale());
            boolean survival = game.gameMode != null && game.gameMode.canHurtPlayer();
            int bars = Math.max(game.gui.leftHeight, game.gui.rightHeight);
            int clearance = survival ? Math.max(43, bars - 6) : 25;
            int effectsHeight = 0;
            for (var effect : game.player.getActiveEffects()) {
                if (effect.showIcon()) {
                    effectsHeight = Math.max(effectsHeight, effect.getEffect().value().isBeneficial() ? 26 : 52);
                }
            }
            var detail = ShipClientConfig.HUD_DETAIL.get();
            var nav = hud.navigation();
            var rows = detail.rows(nav.horizontalSpeed(), nav.heightAboveGround(), nav.dynamicPressure());
            var layout = FlightInstrumentLayout.place(graphics.guiWidth(), usableHeight, clearance,
                            !game.player.getOffhandItem().isEmpty(), subtitleRows, effectsHeight)
                    .withTapeHeights(rows.speedHeight(), rows.altitudeHeight());
            ShipFlightInstruments.render(graphics, game.font, hud, layout, chatHeight, detail, rows);
            boolean dial = detail.showsDial(hud.pilot() != null) && layout.dial().scale() > 0;
            flightChatBottom = layout.chatBottom(graphics.guiHeight(), game.gui.getChat().getWidth() + 8, dial);
            if (dial) {
                // NeoForge positions item names and action bar messages above the occupied hotbar height.
                int occupied = layout.messageHeight(graphics.guiHeight(), flightChatBottom, survival);
                game.gui.leftHeight = Math.max(game.gui.leftHeight, occupied);
                game.gui.rightHeight = Math.max(game.gui.rightHeight, occupied);
            }
        }
    }

    @SubscribeEvent
    public static void positionChat(CustomizeGuiOverlayEvent.Chat event) {
        if (event.getPosY() > flightChatBottom) {
            // Gui.renderChat divides the requested offset by the player's chat scale.
            float scale = (float) Minecraft.getInstance().gui.getChat().getScale();
            event.setPosY(event.getPosY() - Math.round((event.getPosY() - flightChatBottom) * scale));
        }
    }

    record Hud(List<Component> lines) {
        static Hud capture(AssembledShipEntity ship, ClientLevel level, float partialTick) {
            var lines = new ArrayList<Component>();
            var engines = ship.enginesOn() ? Component.translatable("flight.blockspaceprogram.engines_on")
                    : Component.translatable("flight.blockspaceprogram.engines_off").withStyle(ChatFormatting.RED);
            var status = Component.translatable("flight.blockspaceprogram.status", ship.throttle(), engines,
                    String.format(Locale.ROOT, "%.1f", ship.fuel()), String.format(Locale.ROOT, "%.0f", ship.electric()));
            var power = Component.translatable("flight.blockspaceprogram.instruments.net_power",
                    FlightInstrumentReadouts.signedWatts(ship.netPower()));
            status.append("   ").append(ship.netPower() < -1 ? power.withStyle(ChatFormatting.RED) : power);
            int stage = ship.activeStage();
            status.append("   ").append(stage < 0 ? Component.translatable("flight.blockspaceprogram.stage_waiting")
                    : Component.translatable("flight.blockspaceprogram.stage", stage + 1));
            int damaged = ship.damagedPartCount();
            if (damaged > 0) {
                status.append("   ").append(Component.translatable("flight.blockspaceprogram.damage", damaged)
                        .withStyle(ChatFormatting.RED));
            }
            lines.add(status);
            var modes = Component.translatable("flight.blockspaceprogram.modes",
                    Component.translatable("flight.blockspaceprogram.attitude." + ship.attitudeMode().id()),
                    Component.translatable("flight.blockspaceprogram.throttle." + ship.throttleMode().id()));
            modes.append("   ").append(Component.translatable(ship.rcsEnabled()
                    ? "flight.blockspaceprogram.rcs_on" : "flight.blockspaceprogram.rcs_off"));
            var player = Minecraft.getInstance().player;
            int reference = ship.controlReference();
            if (reference >= 0 && player != null && ship.isPilot(player)) {
                modes.append("   ").append(Component.translatable("flight.blockspaceprogram.instruments.control_reference",
                        ShipPanelScreen.nodeName(ship.design(), reference)));
            }
            lines.add(modes);
            float heat = ship.reentryHeatRatio();
            if (heat > 0) {
                lines.add(Component.translatable("flight.blockspaceprogram.reentry_heat", Math.round(100 * heat))
                        .withStyle(heat > 1 ? ChatFormatting.RED : ChatFormatting.GOLD));
            }
            byte[] parachutes = ship.parachuteStates();
            if (parachutes.length > 0) {
                lines.add(parachuteStatus(parachutes));
            }
            var orbit = OrbitalRegionClient.flightOrbit(level, ship.getUUID());
            if (orbit != null && Double.isFinite(orbit.periapsis())) {
                lines.add(Component.translatable("flight.blockspaceprogram.orbit_heights", Math.round(orbit.altitude()), Math.round(orbit.periapsis())));
            }
            ClientManeuver.addHudLines(lines, ship, partialTick);
            ClientRendezvous.addHudLines(lines, ship, partialTick);
            return new Hud(lines);
        }
    }

    private static Component parachuteStatus(byte[] states) {
        if (states.length == 1) {
            var phase = ParachuteDeployment.phase(states[0]);
            return Component.translatable("flight.blockspaceprogram.parachute",
                    Component.translatable("flight.blockspaceprogram.parachute." + phase.id()));
        }
        int[] counts = new int[Phase.values().length];
        for (byte state : states) {
            counts[ParachuteDeployment.phase(state).ordinal()]++;
        }
        return Component.translatable("flight.blockspaceprogram.parachute_counts", counts[Phase.STOWED.ordinal()],
                counts[Phase.ARMED.ordinal()], counts[Phase.SEMI_OPEN.ordinal()], counts[Phase.FULL_OPEN.ordinal()]);
    }
}
