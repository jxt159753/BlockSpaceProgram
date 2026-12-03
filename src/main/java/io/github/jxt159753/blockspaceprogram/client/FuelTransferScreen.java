package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking.Request;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

final class FuelTransferScreen extends ShipPanelScreen {
    private static final int ROW_TOP = CONTENT_TOP + 24;
    private static final int ROW_HEIGHT = 43;
    private static final int SOURCE_COLOR = 0xFF40D4FF;
    private static final int TARGET_COLOR = 0xFFFFAB42;
    @Nullable
    private FuelTransfer.Reading reading;
    private int source = -1;
    private int target = -1;
    private int page;
    private int rows;
    private Button start;
    private Button stop;

    FuelTransferScreen(AssembledShipEntity ship) {
        super(ship, Page.FUEL);
    }

    @Override
    protected void init() {
        super.init();
        rows = Math.clamp((height - ROW_TOP - 54) / ROW_HEIGHT, 1, 6);
        page = Math.min(page, lastPage());
        rebuildButtons();
    }

    @Override
    void resetReading() {
        reading = null;
        source = target = -1;
        page = 0;
        rebuildButtons();
    }

    @Override
    void requestReading() {
        FuelTransferClient.requestReading(ship);
    }

    void update(FuelTransfer.Reading next) {
        boolean newLayout = reading == null || reading.layout() != next.layout();
        if (newLayout) {
            source = target = -1;
            page = 0;
        }
        if (next.order() != null && (newLayout || !Objects.equals(reading.order(), next.order()))) {
            source = next.order().source();
            target = next.order().target();
        }
        reading = next;
        if (newLayout) {
            rebuildButtons();
        } else {
            updateActions();
        }
    }

    @Override
    List<Integer> highlightedNodes() {
        var segment = segment(source);
        return segment == null ? List.of() : segment.nodes();
    }

    @Override
    List<Integer> targetNodes() {
        var segment = segment(target);
        return segment == null ? List.of() : segment.nodes();
    }

    private void send(Action action) {
        PacketDistributor.sendToServer(new Request(ship.getId(), action, reading == null ? 0 : reading.layout(), source, target));
    }

    private List<FuelTransfer.Segment> segments() {
        return reading == null ? List.of() : reading.segments();
    }

    @Nullable
    private FuelTransfer.Segment segment(int id) {
        for (var segment : segments()) {
            if (segment.id() == id) {
                return segment;
            }
        }
        return null;
    }

    private int lastPage() {
        return Math.max(0, (segments().size() - 1) / rows);
    }

    private List<FuelTransfer.Segment> visible() {
        var items = segments();
        return items.subList(page * rows, Math.min(items.size(), (page + 1) * rows));
    }

    private int actionY() {
        return ROW_TOP + Math.max(1, visible().size()) * ROW_HEIGHT + 4;
    }

    private void rebuildButtons() {
        rebuildTabs();
        int right = LEFT + panelWidth;
        var items = visible();
        for (int row = 0; row < items.size(); row++) {
            int id = items.get(row).id();
            int y = ROW_TOP + row * ROW_HEIGHT + 4;
            addRenderableWidget(Button.builder(fuelText("source"), button -> {
                source = id;
                if (target == id) {
                    target = -1;
                }
                updateActions();
            }).bounds(right - 76, y, 34, 20).build());
            addRenderableWidget(Button.builder(fuelText("target"), button -> {
                target = id;
                if (source == id) {
                    source = -1;
                }
                updateActions();
            }).bounds(right - 40, y, 34, 20).build());
        }
        int y = actionY();
        start = addRenderableWidget(Button.builder(fuelText("start"), button -> send(Action.START))
                .bounds(LEFT + 6, y, 62, 20).build());
        stop = addRenderableWidget(Button.builder(fuelText("stop"), button -> send(Action.STOP))
                .bounds(LEFT + 70, y, 46, 20).build());
        if (lastPage() > 0) {
            addRenderableWidget(Button.builder(Component.literal("<"), button -> setPage(page - 1))
                    .bounds(right - 55, y, 22, 20).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), button -> setPage(page + 1))
                    .bounds(right - 29, y, 22, 20).build()).active = page < lastPage();
        }
        updateActions();
    }

    private void setPage(int next) {
        page = next;
        rebuildButtons();
    }

    private void updateActions() {
        var from = segment(source);
        var to = segment(target);
        start.active = from != null && to != null && from.fuel() > 0 && to.fuel() < to.capacity();
        stop.active = reading != null && reading.order() != null;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawPanel(graphics, actionY() + 26);
        Component condition = reading == null ? fuelText("loading")
                : reading.order() == null ? fuelText("idle") : fuelText("running", reading.order().source(), reading.order().target());
        graphics.drawString(font, condition, LEFT + 7, CONTENT_TOP, reading != null && reading.order() != null ? SOURCE_COLOR : TEXT_COLOR);
        if (reading != null) {
            graphics.drawString(font, fuelText("delta_v", amount(reading.deltaV())), LEFT + 7, CONTENT_TOP + 11, TEXT_COLOR);
        }
        var items = visible();
        for (int row = 0; row < items.size(); row++) {
            drawSegment(graphics, items.get(row), ROW_TOP + row * ROW_HEIGHT);
        }
        if (lastPage() > 0) {
            graphics.drawString(font, (page + 1) + "/" + (lastPage() + 1), LEFT + 123, actionY() + 6, TEXT_COLOR);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawSegment(GuiGraphics graphics, FuelTransfer.Segment segment, int y) {
        int color = segment.id() == source ? SOURCE_COLOR : segment.id() == target ? TARGET_COLOR : TEXT_COLOR;
        int x = LEFT + 7;
        int barWidth = panelWidth - 89;
        graphics.fill(LEFT + 4, y, LEFT + panelWidth - 4, y + ROW_HEIGHT - 2, 0xAA253245);
        var stage = segment.separationStage() < 0 ? fuelText("unassigned") : fuelText("stage", segment.separationStage() + 1);
        var label = fuelText("segment", segment.id()).append("  ").append(stage);
        graphics.drawString(font, label, x, y + 3, color);
        graphics.drawString(font, sizeLabel(segment), x, y + 14, TEXT_COLOR);
        graphics.drawString(font, fuelText("amount", amount(segment.fuel()), amount(segment.capacity())), x, y + 25, TEXT_COLOR);
        graphics.fill(x, y + 35, x + barWidth, y + 38, 0xFF0D141E);
        if (segment.capacity() > 0) {
            int filled = (int) Math.round(barWidth * (segment.fuel() / segment.capacity()));
            graphics.fill(x, y + 35, x + filled, y + 38, color);
        }
    }

    private Component sizeLabel(FuelTransfer.Segment segment) {
        if (design == null) {
            return Component.empty();
        }
        int parts = 0;
        int blocks = 0;
        for (int id : segment.nodes()) {
            if (id < 0 || id >= design.nodes().size()) {
                continue;
            }
            var node = design.nodes().get(id);
            if (node.hull() == null) {
                parts++;
            } else {
                blocks += node.hull().size();
            }
        }
        if (blocks == 0) {
            return fuelText("parts", parts);
        }
        return parts == 0 ? fuelText("blocks", blocks) : fuelText("blocks", blocks).append(" · ").append(fuelText("parts", parts));
    }

    private static String amount(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static MutableComponent fuelText(String key, Object... arguments) {
        return Component.translatable("fuel_transfer.blockspaceprogram." + key, arguments);
    }
}
