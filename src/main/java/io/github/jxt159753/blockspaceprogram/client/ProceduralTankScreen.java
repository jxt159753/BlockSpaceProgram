package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.GenerateTank;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.PacketDistributor;

final class ProceduralTankScreen extends Screen {
    private static final int PANEL_WIDTH = 248;
    private static final int PANEL_HEIGHT = 219;
    private static final int WHITE = 0xFFF1F5FB;
    private static final int MUTED = 0xFFAEBECF;
    private final AssemblyScreen parent;
    private int bottom = 10;
    private int top = 10;
    private int length = 16;
    private DyeColor color = DyeColor.WHITE;
    private Button generate;

    ProceduralTankScreen(AssemblyScreen parent) {
        super(Component.translatable("assembly.blockspaceprogram.procedural_tank"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = left();
        int y = panelTop();
        int x = left + 12;
        int rowWidth = PANEL_WIDTH - 24;
        addRenderableWidget(new DimensionSlider(x, y + 27, rowWidth, "bottom", bottom, ProceduralTank.MAX_DIAMETER,
                value -> bottom = value));
        addRenderableWidget(new DimensionSlider(x, y + 50, rowWidth, "top", top, ProceduralTank.MAX_DIAMETER,
                value -> top = value));
        addRenderableWidget(new DimensionSlider(x, y + 73, rowWidth, "length", length, ProceduralTank.MAX_LENGTH,
                value -> length = value));
        for (DyeColor dye : DyeColor.values()) {
            int id = dye.getId();
            addRenderableWidget(new ColorSwatch(x + (id % 8) * 28, y + 112 + (id / 8) * 20, dye));
        }
        generate = addRenderableWidget(Button.builder(text("generate"), button -> generate())
                .bounds(x, y + 187, 110, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(x + 114, y + 187, 110, 20).build());
    }

    private void generate() {
        PacketDistributor.sendToServer(new GenerateTank(parent.getMenu().containerId, bottom, top, length, color.getId()));
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var player = minecraft.player;
        if (player == null || player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        int left = left();
        int y = panelTop();
        int x = left + 12;
        graphics.fill(0, 0, width, height, 0xF4111721);
        graphics.fill(left, y, left + PANEL_WIDTH, y + PANEL_HEIGHT, 0xFF1C283A);
        graphics.fill(left, y, left + PANEL_WIDTH, y + 22, 0xFF263247);
        graphics.drawCenteredString(font, getTitle(), width / 2, y + 7, WHITE);
        graphics.drawString(font, text("color", colorName(color)), x, y + 99, MUTED);

        generate.active = false;
        var material = parent.getMenu().tankMaterial();
        if (material != null) {
            var stats = ProceduralTank.create(bottom, top, length, color).stats(material);
            if (stats.finite()) {
                graphics.drawString(font, text("fuel", value(stats.fuelCapacity())), x, y + 153, WHITE);
                var dryMass = text("mass", value(stats.dryMass()));
                graphics.drawString(font, dryMass, left + PANEL_WIDTH - 12 - font.width(dryMass), y + 153, WHITE);
                generate.active = true;
                var cost = player.hasInfiniteMaterials() ? text("creative") : text("cost", stats.cost());
                graphics.drawString(font, cost, x, y + 169, MUTED);
            } else {
                graphics.drawString(font, Component.translatable("assembly.blockspaceprogram.tank_material_invalid"),
                        x, y + 153, 0xFFFF7D7D);
            }
        } else {
            graphics.drawString(font, text("loading"), x, y + 153, MUTED);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private int left() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int panelTop() {
        return Math.max(2, (height - PANEL_HEIGHT) / 2);
    }

    private static Component colorName(DyeColor dye) {
        return Component.translatable("color.minecraft." + dye.getName());
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("procedural_tank.blockspaceprogram." + key, args);
    }

    private static String value(double quantity) {
        return String.format(Locale.ROOT, "%.1f", quantity);
    }

    private static final class DimensionSlider extends AbstractSliderButton {
        private final String label;
        private final int max;
        private final IntConsumer change;

        DimensionSlider(int x, int y, int width, String label, int quarters, int max, IntConsumer change) {
            super(x, y, width, 20, Component.empty(),
                    (double) (quarters - ProceduralTank.MIN_DIMENSION) / (max - ProceduralTank.MIN_DIMENSION));
            this.label = label;
            this.max = max;
            this.change = change;
            updateMessage();
        }

        private int quarters() {
            return (int) Math.round(Mth.lerp(value, ProceduralTank.MIN_DIMENSION, max));
        }

        @Override
        protected void updateMessage() {
            setMessage(text(label, ProceduralTank.formatDimension(quarters())));
        }

        @Override
        protected void applyValue() {
            change.accept(quarters());
        }
    }

    private final class ColorSwatch extends Button {
        private final DyeColor dye;

        ColorSwatch(int x, int y, DyeColor dye) {
            super(x, y, 24, 17, colorName(dye), button -> color = dye, DEFAULT_NARRATION);
            this.dye = dye;
            setTooltip(Tooltip.create(colorName(dye)));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            int frame = color == dye ? WHITE : isHoveredOrFocused() ? MUTED : 0xFF101925;
            graphics.fill(x, y, x + getWidth(), y + getHeight(), frame);
            graphics.fill(x + 2, y + 2, x + getWidth() - 2, y + getHeight() - 2,
                    0xFF000000 | dye.getTextureDiffuseColor());
        }
    }
}
