package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.RotationDirection;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

final class ShipWrenchWheel extends Screen {
    private static final Mode[] MODES = Mode.values();
    private static final Scope[] SCOPES = Scope.values();
    private static final RotationDirection[] DIRECTIONS = RotationDirection.values();
    private static final int INNER = 34;
    private static final int ROTATION_INNER = 40;
    private static final int SPLIT = 70;
    private static final int OUTER = 106;
    private static final int SWATCH = 11;
    private static final int PALETTE_HALF = 2 * SWATCH;
    private static final int DIRECTION_WIDTH = 32;
    private static final int DIRECTION_HEIGHT = 14;
    private static final int DIRECTION_HALF_HEIGHT = 3 * DIRECTION_HEIGHT / 2;
    private static final double TOP = -Math.PI / 2;
    private static final int ACTIVE = 0xF0326379;
    private static final int INACTIVE = 0xD51C262F;

    private final InteractionHand hand;
    private final ItemStack stack;
    private Mode mode;
    private Scope scope;
    private DyeColor color;
    private RotationDirection direction;

    ShipWrenchWheel(InteractionHand hand, ItemStack stack) {
        super(Component.translatable("item.blockspaceprogram.ship_assembler"));
        this.hand = hand;
        this.stack = stack;
        var settings = ShipWrenchSettings.get(stack);
        mode = settings.mode();
        scope = settings.scope();
        color = settings.color();
        direction = settings.direction();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        if (ShipWrenchClient.WHEEL.matches(key, scanCode)) {
            var window = minecraft.getWindow();
            mouseMoved(minecraft.mouseHandler.xpos() * width / window.getScreenWidth(),
                    minecraft.mouseHandler.ypos() * height / window.getScreenHeight());
            confirm();
            return true;
        }
        return super.keyReleased(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (ShipWrenchClient.WHEEL.matchesMouse(button)) {
            mouseMoved(x, y);
            confirm();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void confirm() {
        ShipWrenchClient.confirm(minecraft, hand, stack, new ShipWrenchSettings(mode, scope, color, direction));
        onClose();
    }

    @Override
    public void mouseMoved(double x, double y) {
        double dx = (x - width / 2.0) / scale();
        double dy = (y - height / 2.0) / scale();
        double radius = Math.hypot(dx, dy);
        if (radius >= SPLIT && radius <= OUTER) {
            mode = MODES[sector(dx, dy, MODES.length)];
        } else if (mode.usesScope() && radius >= scopeInnerRadius() && radius < SPLIT) {
            scope = SCOPES[sector(dx, dy, SCOPES.length)];
        } else if (mode == Mode.PAINT && dx >= -PALETTE_HALF && dx < PALETTE_HALF && dy >= -PALETTE_HALF && dy < PALETTE_HALF) {
            int xInPalette = (int) (dx + PALETTE_HALF);
            int yInPalette = (int) (dy + PALETTE_HALF);
            if (inSwatch(xInPalette) && inSwatch(yInPalette)) {
                color = DyeColor.byId(yInPalette / SWATCH * 4 + xInPalette / SWATCH);
            }
        } else if (mode == Mode.ROTATE && dx >= -DIRECTION_WIDTH && dx < DIRECTION_WIDTH
                && dy >= -DIRECTION_HALF_HEIGHT && dy < DIRECTION_HALF_HEIGHT) {
            int column = (int) (dx + DIRECTION_WIDTH) / DIRECTION_WIDTH;
            int row = (int) (dy + DIRECTION_HALF_HEIGHT) / DIRECTION_HEIGHT;
            direction = DIRECTIONS[row * 2 + column];
        }
    }

    private int scopeInnerRadius() {
        return mode == Mode.ROTATE ? ROTATION_INNER : INNER;
    }

    private static boolean inSwatch(int coordinate) {
        int offset = coordinate % SWATCH;
        return offset > 0 && offset < SWATCH - 1;
    }

    private static int sector(double x, double y, int count) {
        double step = Math.TAU / count;
        return Math.floorMod((int) Math.floor((Math.atan2(y, x) - TOP) / step + 0.5), count);
    }

    private float scale() {
        return Math.min(1.0F, Math.min(width, height) / 264.0F);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var poses = graphics.pose();
        poses.pushPose();
        poses.translate(width / 2.0, height / 2.0, 0.0);
        poses.scale(scale(), scale(), 1.0F);
        var vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        var matrix = poses.last().pose();
        drawBand(vertices, matrix, SPLIT + 1, OUTER, MODES.length, mode.ordinal());
        if (mode.usesScope()) {
            drawBand(vertices, matrix, scopeInnerRadius(), SPLIT - 1, SCOPES.length, scope.ordinal());
        }
        graphics.flush();
        for (var value : MODES) {
            drawLabel(graphics, value.label(), value.ordinal(), MODES.length, (SPLIT + OUTER) / 2, value == mode);
        }
        if (mode.usesScope()) {
            for (var value : SCOPES) {
                drawLabel(graphics, value.label(), value.ordinal(), SCOPES.length, (scopeInnerRadius() + SPLIT) / 2, value == scope);
            }
        }
        if (mode == Mode.PAINT) {
            drawPalette(graphics);
            graphics.drawCenteredString(font, Component.translatable("color.minecraft." + color.getName()), 0, OUTER + 7, 0xFFFFFF);
        } else if (mode == Mode.ROTATE) {
            drawDirections(graphics);
        }
        graphics.drawCenteredString(font, Component.translatable("wrench.blockspaceprogram.confirm",
                Component.keybind(ShipAssemblerItem.WHEEL_KEY)), 0, OUTER + (mode == Mode.PAINT ? 19 : 7), 0xE1EDF4);
        poses.popPose();
    }

    private static void drawBand(VertexConsumer vertices, Matrix4f matrix, int inner, int outer, int count, int selected) {
        double step = Math.TAU / count;
        for (int sector = 0; sector < count; sector++) {
            double start = TOP + step * (sector - 0.5) + 0.022;
            double segment = (step - 0.044) / 16;
            int tint = sector == selected ? ACTIVE : INACTIVE;
            for (int i = 0; i < 16; i++) {
                double a = start + i * segment;
                double b = a + segment;
                vertex(vertices, matrix, inner, a, tint);
                vertex(vertices, matrix, inner, b, tint);
                vertex(vertices, matrix, outer, b, tint);
                vertex(vertices, matrix, outer, a, tint);
            }
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, int radius, double angle, int color) {
        vertices.addVertex(matrix, (float) (Math.cos(angle) * radius), (float) (Math.sin(angle) * radius), 0).setColor(color);
    }

    private void drawLabel(GuiGraphics graphics, Component label, int index, int count, int radius, boolean active) {
        double angle = TOP + Math.TAU * index / count;
        int x = (int) Math.round(radius * Math.cos(angle));
        int y = (int) Math.round(radius * Math.sin(angle)) - font.lineHeight / 2;
        graphics.drawCenteredString(font, label, x, y, active ? 0xFFFFFF : 0xD8E1E6);
    }

    private void drawPalette(GuiGraphics graphics) {
        graphics.fill(-PALETTE_HALF - 1, -PALETTE_HALF - 1, PALETTE_HALF + 1, PALETTE_HALF + 1, INACTIVE);
        for (var dye : DyeColor.values()) {
            int id = dye.getId();
            int x = id % 4 * SWATCH - PALETTE_HALF;
            int y = id / 4 * SWATCH - PALETTE_HALF;
            if (dye == color) {
                graphics.fill(x, y, x + SWATCH, y + SWATCH, 0xFFFFFFFF);
            }
            graphics.fill(x + 1, y + 1, x + SWATCH - 1, y + SWATCH - 1, 0xFF000000 | dye.getTextureDiffuseColor());
        }
    }

    private void drawDirections(GuiGraphics graphics) {
        for (var value : DIRECTIONS) {
            int x = (value.ordinal() % 2 - 1) * DIRECTION_WIDTH;
            int y = value.ordinal() / 2 * DIRECTION_HEIGHT - DIRECTION_HALF_HEIGHT;
            boolean active = value == direction;
            graphics.fill(x + 1, y + 1, x + DIRECTION_WIDTH - 1, y + DIRECTION_HEIGHT - 1, active ? ACTIVE : INACTIVE);
            graphics.drawCenteredString(font, value.label(), x + DIRECTION_WIDTH / 2,
                    y + (DIRECTION_HEIGHT - font.lineHeight) / 2, active ? 0xFFFFFF : 0xD8E1E6);
        }
    }
}
