package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControls;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightModeSelect;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightModeSelect.Category;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.*;

final class ShipFlightModeWheel extends Screen {
    private static final int DEAD_ZONE = 18;
    private static final int SPLIT = 59;
    private static final int ATTITUDE_RADIUS = 116;
    private static final int THROTTLE_RADIUS = 94;
    private static final int DISABLED = 0xD526292C;
    private static final int DISABLED_CURRENT = 0xF0464B4F;
    private static final int OUTLINE = 0xFFD3E6F1;
    private static final int DIM_OUTLINE = 0xFF8B949A;
    private static final int LABEL = 0xD8E1E6;
    private static final int DIM_LABEL = 0xA2A6AA;
    private static final int DIM_ICON = 0xFF989DA2;

    private static final List<Choice> INNER_ATTITUDE = attitudeChoices(MANUAL, KILL_ROTATION, HOLD);
    private static final List<Choice> OUTER_ATTITUDE = attitudeChoices(PROGRADE, NORMAL, RADIAL_OUT, POINT_AT_TARGET,
            MANEUVER, RETROGRADE, ANTI_NORMAL, RADIAL_IN, TARGET_RETROGRADE, ALIGN_DOCKING_PORT);
    private static final List<Choice> THROTTLE = Arrays.stream(new ThrottleMode[]{ThrottleMode.MANUAL,
            ThrottleMode.VERTICAL_SPEED, ThrottleMode.THRUST_TO_WEIGHT, ThrottleMode.MANEUVER}).map(Choice::new).toList();

    private final AssembledShipEntity ship;
    private final KeyMapping key;
    private final Category category;
    private Availability availability;

    ShipFlightModeWheel(AssembledShipEntity ship, KeyMapping key, Category category) {
        super(Component.translatable(key.getName()));
        this.ship = ship;
        this.key = key;
        this.category = category;
        refreshAvailability();
    }

    UUID shipId() {
        return ship.getUUID();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (canSelect()) {
            refreshAvailability();
        } else {
            onClose();
        }
    }

    private boolean canSelect() {
        return minecraft.screen == this && minecraft.isWindowActive() && minecraft.getOverlay() == null
                && minecraft.level == ship.level() && !LiveShipHandoff.proxyActive() && !ship.isRemoved()
                && ship.isFlyingShip() && minecraft.player != null && minecraft.player.getVehicle() == ship
                && ship.isPilot(minecraft.player);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (key.matches(keyCode, scanCode)) {
            var window = minecraft.getWindow();
            confirm(minecraft.mouseHandler.xpos() * width / window.getScreenWidth(),
                    minecraft.mouseHandler.ypos() * height / window.getScreenHeight());
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (key.matchesMouse(button)) {
            confirm(x, y);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void confirm(double mouseX, double mouseY) {
        if (canSelect()) {
            var choice = hovered(mouseX, mouseY);
            if (choice != null) {
                refreshAvailability();
                if (choice.enabled(availability)) {
                    boolean needsTarget = choice.attitude() != null && choice.attitude().needsTarget();
                    PacketDistributor.sendToServer(new ShipFlightModeSelect(ship.getId(), category, choice.id(),
                            needsTarget ? availability.target() : null, needsTarget ? availability.ports() : null));
                }
            }
        }
        onClose();
    }

    private void refreshAvailability() {
        boolean guidance = ClientManeuver.guidance(ship, 1) != null;
        var contact = category == Category.ATTITUDE ? ClientRendezvous.target(shipId()) : null;
        var reading = contact == null ? null : ClientRendezvous.reading(ship, 1, true);
        var pair = reading == null || reading.docking() == null ? null : reading.docking().pair();
        availability = new Availability(guidance, reading == null ? null : contact.ship(), pair);
    }

    @Nullable
    private Choice hovered(double mouseX, double mouseY) {
        double dx = mouseX - width / 2.0;
        double dy = mouseY - height / 2.0;
        double radius = Math.hypot(dx, dy);
        if (radius < DEAD_ZONE || radius > outerRadius() * scale()) {
            return null;
        }
        var choices = category == Category.THROTTLE ? THROTTLE
                : radius < SPLIT * scale() ? INNER_ATTITUDE : OUTER_ATTITUDE;
        return choices.get(RadialWheel.sector(dx, dy, choices.size()));
    }

    private float scale() {
        return RadialWheel.scale(width, height);
    }

    private int outerRadius() {
        return category == Category.ATTITUDE ? ATTITUDE_RADIUS : THROTTLE_RADIUS;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var hovered = hovered(mouseX, mouseY);
        float scale = scale();
        double inner = DEAD_ZONE / scale;
        var poses = graphics.pose();
        poses.pushPose();
        poses.translate(width / 2.0, height / 2.0, 0);
        poses.scale(scale, scale, 1);
        if (category == Category.ATTITUDE) {
            drawRing(graphics, INNER_ATTITUDE, inner, SPLIT - 1, hovered);
            drawRing(graphics, OUTER_ATTITUDE, SPLIT + 1, ATTITUDE_RADIUS, hovered);
        } else {
            drawRing(graphics, THROTTLE, inner, THROTTLE_RADIUS, hovered);
        }
        if (hovered != null) {
            int halfWidth = (font.width(hovered.label()) + 1) / 2 + 4;
            int top = -font.lineHeight / 2;
            graphics.fill(-halfWidth, top - 2, halfWidth, top + font.lineHeight + 1, RadialWheel.INACTIVE);
            graphics.drawCenteredString(font, hovered.label(), 0, top, hovered.enabled(availability) ? 0xFFFFFF : DIM_LABEL);
        }
        graphics.drawCenteredString(font, Component.translatable("wrench.blockspaceprogram.confirm",
                Component.keybind(key.getName())), 0, outerRadius() + 7, 0xE1EDF4);
        poses.popPose();
    }

    private void drawRing(GuiGraphics graphics, List<Choice> choices, double inner, double outer,
            @Nullable Choice hovered) {
        var vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        var matrix = graphics.pose().last().pose();
        double radius = (inner + outer) / 2;
        for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i);
            boolean current = choice.current(ship);
            boolean enabled = choice.enabled(availability);
            int color = enabled ? (current ? RadialWheel.ACTIVE : RadialWheel.INACTIVE)
                    : (current ? DISABLED_CURRENT : DISABLED);
            RadialWheel.fillSector(vertices, matrix, inner, outer, i, choices.size(), color);
            if (choice == hovered) {
                RadialWheel.outlineSector(vertices, matrix, inner, outer, i, choices.size(), enabled ? OUTLINE : DIM_OUTLINE);
            }
        }
        graphics.flush();
        for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i);
            double angle = RadialWheel.angle(i, choices.size());
            int x = (int) Math.round(radius * Math.cos(angle));
            int y = (int) Math.round(radius * Math.sin(angle));
            drawChoice(graphics, matrix, choice, x, y);
        }
    }

    private void drawChoice(GuiGraphics graphics, Matrix4f matrix, Choice choice, int x, int y) {
        boolean enabled = choice.enabled(availability);
        int color = enabled ? (choice.current(ship) ? 0xFFFFFF : LABEL) : DIM_LABEL;
        var lines = font.split(choice.label(), 57);
        int top = y - lines.size() * font.lineHeight / 2;
        var mode = choice.attitude();
        if (mode != null) {
            var vertices = graphics.bufferSource().getBuffer(RenderType.gui());
            int iconColor = enabled ? FlightAttitudeMarkers.color(mode) : DIM_ICON;
            FlightAttitudeMarkers.draw(vertices, matrix, mode, x, top - 2, iconColor);
            graphics.flush();
            top += 8;
        }
        for (var line : lines) {
            graphics.drawCenteredString(font, line, x, top, color);
            top += font.lineHeight;
        }
    }

    private static List<Choice> attitudeChoices(AttitudeMode... modes) {
        return Arrays.stream(modes).map(Choice::new).toList();
    }

    private record Availability(boolean guidance, @Nullable UUID target, @Nullable PortPair ports) {}

    private record Choice(@Nullable AttitudeMode attitude, @Nullable ThrottleMode throttle, String id, Component label) {
        Choice(AttitudeMode mode) {
            this(mode, null, mode.id(), Component.translatable("flight.blockspaceprogram.attitude." + mode.id()));
        }

        Choice(ThrottleMode mode) {
            this(null, mode, mode.id(), Component.translatable("flight.blockspaceprogram.throttle." + mode.id()));
        }

        boolean enabled(Availability availability) {
            return attitude != null ? ShipFlightControls.attitudeModeUnavailable(attitude, availability.guidance(),
                    availability.target() != null, availability.ports() != null) == null
                    : ShipFlightControls.throttleModeUnavailable(throttle, availability.guidance()) == null;
        }

        boolean current(AssembledShipEntity ship) {
            return attitude != null ? ship.attitudeMode() == attitude : ship.throttleMode() == throttle;
        }
    }
}
