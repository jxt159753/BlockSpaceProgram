package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

abstract class ShipPanelScreen extends Screen {
    enum Page { FUEL, ENGINES, JOINTS }

    static final int LEFT = 8;
    static final int TOP = 8;
    static final int CONTENT_TOP = TOP + 46;
    static final int TEXT_COLOR = 0xFFE7EBF1;
    final AssembledShipEntity ship;
    private final Page page;
    @Nullable ShipDesign design;
    int panelWidth;
    private int ticks;

    ShipPanelScreen(AssembledShipEntity ship, Page page) {
        super(text("title"));
        this.ship = ship;
        this.page = page;
        design = ship.design();
    }

    final boolean hasCurrentDesign() {
        return design == ship.design();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(400, width - 2 * LEFT);
    }

    @Override
    public final boolean isPauseScreen() {
        return false;
    }

    @Override
    public final void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public final void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || minecraft.player.getVehicle() != ship || !ship.isFlyingShip()) {
            onClose();
            return;
        }
        if (!hasCurrentDesign()) {
            design = ship.design();
            ticks = 0;
            resetReading();
        }
        if (ticks++ % 5 == 0) {
            requestReading();
        }
        tickPage();
    }

    abstract void resetReading();

    abstract void requestReading();

    void tickPage() {}

    List<Integer> highlightedNodes() {
        return List.of();
    }

    List<Integer> targetNodes() {
        return List.of();
    }

    final void rebuildTabs() {
        clearWidgets();
        addRenderableWidget(Button.builder(text("fuel"), button -> ShipPanelClient.open(ship, Page.FUEL))
                .bounds(LEFT + 6, TOP + 20, 76, 20).build()).active = page != Page.FUEL;
        addRenderableWidget(Button.builder(text("engines"), button -> ShipPanelClient.open(ship, Page.ENGINES))
                .bounds(LEFT + 85, TOP + 20, 76, 20).build()).active = page != Page.ENGINES;
        addRenderableWidget(Button.builder(text("joints"), button -> ShipPanelClient.open(ship, Page.JOINTS))
                .bounds(LEFT + 164, TOP + 20, 76, 20).build()).active = page != Page.JOINTS && ShipPanelClient.canControlJoints(ship);
    }

    final void drawPanel(GuiGraphics graphics, int bottom) {
        int right = LEFT + panelWidth;
        graphics.fill(LEFT, TOP, right, bottom, 0xE9161D29);
        graphics.fill(LEFT, TOP, right, TOP + 2, 0xFF5E738B);
        graphics.drawString(font, title, LEFT + 7, TOP + 7, TEXT_COLOR);
    }

    static Component nodeName(@Nullable ShipDesign design, int index) {
        if (design == null || index < 0 || index >= design.nodes().size()) {
            return Component.empty();
        }
        var part = design.nodes().get(index).part();
        return part == null ? text("hull", index + 1)
                : part.name().orElseGet(() -> Component.translatable(BlockSpaceProgram.PART.get().getDescriptionId()));
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("ship_panel.blockspaceprogram." + key, args);
    }
}
