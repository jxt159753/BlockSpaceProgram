package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.EngineControlNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Change;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Status;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Target;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

final class EngineControlScreen extends ShipPanelScreen {
    private static final int ROW_TOP = CONTENT_TOP + 13;
    private static final int ROW_HEIGHT = 26;
    private static final int LIMIT_WIDTH = 108;
    private static final int TOGGLE_WIDTH = 54;
    private static final int MUTED = 0xFFADBCCD;
    private static final int WARNING = 0xFFFFB461;
    @Nullable private EngineControlNetworking.Snapshot snapshot;
    @Nullable private ShipEngineSettings shownSettings;
    private List<Row> rows = List.of();
    private final List<RowWidgets> widgets = new ArrayList<>();
    private List<Integer> hoveredNodes = List.of();
    private int page;
    private int pageSize;

    EngineControlScreen(AssembledShipEntity ship) {
        super(ship, Page.ENGINES);
    }

    @Override
    protected void init() {
        super.init();
        pageSize = Math.max(1, (height - ROW_TOP - 64) / ROW_HEIGHT);
        page = Math.min(page, lastPage());
        rebuildRows();
    }

    @Override
    void resetReading() {
        snapshot = null;
        rows = List.of();
        page = 0;
        rebuildRows();
    }

    @Override
    void requestReading() {
        PacketDistributor.sendToServer(new EngineControlNetworking.Request(ship.getId(), 0, List.of()));
    }

    @Override
    void tickPage() {
        if (ship.engineSettings() != shownSettings) {
            refreshWidgets();
        }
    }

    void update(EngineControlNetworking.Snapshot next) {
        boolean layoutChanged = snapshot == null || snapshot.layout() != next.layout();
        if (layoutChanged) {
            var nextRows = groupRows(next.rows());
            if (nextRows == null) {
                resetReading();
                return;
            }
            rows = nextRows;
            page = 0;
        }
        snapshot = next;
        if (layoutChanged) {
            rebuildRows();
        } else {
            refreshWidgets();
        }
    }

    @Nullable
    private List<Row> groupRows(List<EngineControlNetworking.Row> readings) {
        if (design == null) {
            return null;
        }
        int index = 0;
        var segments = new LinkedHashMap<Integer, List<Mount>>();
        for (int node = 0; node < design.nodes().size(); node++) {
            int count = design.nodes().get(node).engines().size();
            for (int ordinal = 0; ordinal < count; ordinal++) {
                if (index >= readings.size() || readings.get(index).node() != node) {
                    return null;
                }
                int segment = readings.get(index).segment();
                segments.computeIfAbsent(segment, id -> new ArrayList<>()).add(new Mount(index + 1, node, ordinal));
                index++;
            }
        }
        if (index != readings.size()) {
            return null;
        }
        var result = new ArrayList<Row>();
        segments.forEach((segment, mounts) -> {
            var nodes = new LinkedHashMap<Integer, List<Mount>>();
            mounts.forEach(mount -> nodes.computeIfAbsent(mount.node(), id -> new ArrayList<>()).add(mount));
            result.add(new Row(Target.SEGMENT, segment, mounts, List.copyOf(nodes.keySet())));
            nodes.forEach((node, engines) -> {
                var highlighted = List.of(node);
                result.add(new Row(Target.NODE, node, engines, highlighted));
                for (var mount : engines) {
                    result.add(new Row(Target.ENGINE, mount.number(), List.of(mount), highlighted));
                }
            });
        });
        return result;
    }

    @Override
    List<Integer> highlightedNodes() {
        return hoveredNodes;
    }

    private void send(Row row, @Nullable Boolean enabled, @Nullable Integer limit) {
        if (snapshot != null && snapshot.mayEdit() && hasCurrentDesign()) {
            var change = new Change(row.target(), row.id(), enabled, limit);
            PacketDistributor.sendToServer(new EngineControlNetworking.Request(ship.getId(), snapshot.layout(), List.of(change)));
        }
    }

    private int lastPage() {
        return rows.isEmpty() ? 0 : (rows.size() - 1) / pageSize;
    }

    private List<Row> visibleRows() {
        return rows.subList(page * pageSize, Math.min(rows.size(), (page + 1) * pageSize));
    }

    private int footerY() {
        return ROW_TOP + Math.max(1, visibleRows().size()) * ROW_HEIGHT + 4;
    }

    private void rebuildRows() {
        rebuildTabs();
        widgets.clear();
        hoveredNodes = List.of();
        int sliderX = LEFT + panelWidth - LIMIT_WIDTH - 6;
        int y = ROW_TOP + 2;
        for (var row : visibleRows()) {
            var toggle = addRenderableWidget(Button.builder(Component.empty(), button ->
                    send(row, !Boolean.TRUE.equals(row.enabled(ship.engineSettings())), null))
                    .bounds(sliderX - TOGGLE_WIDTH - 4, y, TOGGLE_WIDTH, 20).build());
            var slider = addRenderableWidget(new LimitSlider(sliderX, y, row));
            widgets.add(new RowWidgets(row, toggle, slider));
            y += ROW_HEIGHT;
        }
        if (lastPage() > 0) {
            int right = LEFT + panelWidth;
            addRenderableWidget(Button.builder(Component.literal("<"), button -> setPage(page - 1))
                    .bounds(right - 54, footerY(), 22, 20).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), button -> setPage(page + 1))
                    .bounds(right - 28, footerY(), 22, 20).build()).active = page < lastPage();
        }
        refreshWidgets();
    }

    private void refreshWidgets() {
        shownSettings = ship.engineSettings();
        boolean mayEdit = snapshot != null && snapshot.mayEdit();
        for (var row : widgets) {
            Boolean enabled = row.row().enabled(shownSettings);
            row.toggle().setMessage(text(enabled == null ? "mixed" : enabled ? "on" : "off"));
            row.toggle().active = mayEdit;
            row.slider().active = mayEdit;
            row.slider().sync(row.row().limit(shownSettings));
        }
    }

    private void setPage(int next) {
        page = next;
        rebuildRows();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x >= LEFT && x < LEFT + panelWidth && y >= ROW_TOP && y < footerY() && vertical != 0 && lastPage() > 0) {
            int next = Math.clamp(page + (vertical < 0 ? 1 : -1), 0, lastPage());
            if (page != next) {
                setPage(next);
            }
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int footer = footerY();
        drawPanel(graphics, footer + 55);
        hoveredNodes = List.of();
        if (snapshot == null) {
            graphics.drawString(font, text("loading"), LEFT + 7, CONTENT_TOP, MUTED);
        } else if (rows.isEmpty()) {
            graphics.drawString(font, text("no_engines"), LEFT + 7, CONTENT_TOP, MUTED);
        } else if (!snapshot.mayEdit()) {
            graphics.drawString(font, text("read_only"), LEFT + 7, CONTENT_TOP, MUTED);
        }
        Component tooltip = null;
        int y = ROW_TOP;
        int right = LEFT + panelWidth;
        int textRight = right - LIMIT_WIDTH - TOGGLE_WIDTH - 14;
        var settings = ship.engineSettings();
        for (var row : visibleRows()) {
            boolean hovered = mouseX >= LEFT + 4 && mouseX < right - 4 && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
            if (hovered) {
                hoveredNodes = row.nodes();
            }
            graphics.fill(LEFT + 4, y, right - 4, y + ROW_HEIGHT - 2, hovered ? 0xDD344C64 : 0xAA253245);
            var label = rowLabel(row);
            int x = LEFT + 7 + switch (row.target()) {
                case SEGMENT -> 0;
                case NODE -> 8;
                case ENGINE -> 16;
            };
            graphics.enableScissor(x, y, textRight, y + ROW_HEIGHT - 2);
            graphics.drawString(font, label, x, y + (row.target() == Target.ENGINE ? 3 : 8), TEXT_COLOR);
            if (row.target() == Target.ENGINE && snapshot != null && design != null) {
                var mount = row.mounts().getFirst();
                var node = design.nodes().get(mount.node());
                var status = snapshot.rows().get(mount.number() - 1).status();
                var setting = settings.get(mount.node(), mount.ordinal());
                double thrust = node.engines().get(mount.ordinal()).performance().thrust() * setting.limit() / 100_000;
                var detail = Component.empty().append(statusText(status, node.engineStage())).append("  ·  ")
                        .append(text("kn", number(thrust, "%.2f")));
                graphics.drawString(font, detail, x, y + 14, status == Status.WORKING ? TEXT_COLOR : MUTED);
                if (hovered && mouseX < textRight && (font.width(label) > textRight - x || font.width(detail) > textRight - x)) {
                    tooltip = label.copy().append("  ·  ").append(detail);
                }
            } else if (hovered && mouseX < textRight && font.width(label) > textRight - x) {
                tooltip = label;
            }
            graphics.disableScissor();
            y += ROW_HEIGHT;
        }
        drawBalance(graphics, footer);
        if (lastPage() > 0) {
            graphics.drawString(font, (page + 1) + "/" + (lastPage() + 1), right - 88, footer + 6, MUTED);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (tooltip != null) {
            graphics.renderTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    private Component rowLabel(Row row) {
        return switch (row.target()) {
            case SEGMENT -> Component.translatable("fuel_transfer.blockspaceprogram.segment", row.id());
            case NODE -> text("node", row.id() + 1, nodeName(row.id()));
            case ENGINE -> text("engine", row.id(), nodeName(row.mounts().getFirst().node()));
        };
    }

    private Component nodeName(int index) {
        if (design == null) {
            return Component.empty();
        }
        var part = design.nodes().get(index).part();
        return part == null ? text("hull", index + 1)
                : part.name().orElseGet(() -> Component.translatable(BlockSpaceProgram.PART.get().getDescriptionId()));
    }

    private static Component statusText(Status status, int stage) {
        if (status == Status.WAITING) {
            return stage < 0 ? text("status.unstaged") : text("status.waiting", stage + 1);
        }
        return text("status." + status.id());
    }

    private void drawBalance(GuiGraphics graphics, int y) {
        var balance = snapshot == null ? null : snapshot.balance();
        double thrust = balance == null ? Double.NaN : balance.thrust() / 1000;
        double weight = balance == null ? Double.NaN : balance.thrustToWeight();
        double angle = balance == null ? Double.NaN : balance.angle();
        double torque = balance == null ? Double.NaN : balance.imbalance() * 100;
        int x = LEFT + 7;
        graphics.drawString(font, text("balance.thrust", number(thrust, "%.2f kN")), x, y + 4, TEXT_COLOR);
        graphics.drawString(font, text("balance.twr", number(weight, "%.2f")), x, y + 16, TEXT_COLOR);
        graphics.drawString(font, text("balance.angle", number(angle, "%.1f°")), x, y + 28, angle > 5 ? WARNING : TEXT_COLOR);
        graphics.drawString(font, text("balance.torque", number(torque, "%.0f%%")), x, y + 40, torque > 100 ? WARNING : TEXT_COLOR);
    }

    private static String number(double value, String format) {
        return Double.isNaN(value) ? "—" : Double.isInfinite(value) ? "∞" : String.format(Locale.ROOT, format, value);
    }

    private record Mount(int number, int node, int ordinal) {}

    private record Row(Target target, int id, List<Mount> mounts, List<Integer> nodes) {
        @Nullable Boolean enabled(ShipEngineSettings settings) {
            var first = setting(settings, mounts.getFirst());
            return mounts.stream().allMatch(mount -> setting(settings, mount).enabled() == first.enabled()) ? first.enabled() : null;
        }

        @Nullable Integer limit(ShipEngineSettings settings) {
            var first = setting(settings, mounts.getFirst());
            return mounts.stream().allMatch(mount -> setting(settings, mount).limit() == first.limit()) ? first.limit() : null;
        }

        private static ShipEngineSettings.Setting setting(ShipEngineSettings settings, Mount mount) {
            return settings.get(mount.node(), mount.ordinal());
        }
    }

    private record RowWidgets(Row row, Button toggle, LimitSlider slider) {}

    private final class LimitSlider extends AbstractSliderButton {
        private final Row row;
        @Nullable private Integer synced;
        private boolean dragging;
        private boolean preview;

        LimitSlider(int x, int y, Row row) {
            super(x, y, LIMIT_WIDTH, 20, Component.empty(), 1);
            this.row = row;
        }

        void sync(@Nullable Integer limit) {
            if (!dragging) {
                synced = limit;
                value = limit == null ? 0.5 : limit / 100.0;
                preview = false;
                updateMessage();
            }
        }

        @Override
        public void onClick(double x, double y) {
            dragging = true;
            preview = true;
            super.onClick(x, y);
        }

        @Override
        public void onRelease(double x, double y) {
            if (dragging) {
                dragging = false;
                commit();
            }
            super.onRelease(x, y);
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            return active && super.keyPressed(key, scan, modifiers);
        }

        @Override
        protected void updateMessage() {
            setMessage(!preview && synced == null ? text("limit_mixed") : text("limit", percent()));
        }

        @Override
        protected void applyValue() {
            preview = true;
            value = percent() / 100.0;
            if (!dragging) {
                commit();
            }
        }

        private int percent() {
            return (int) Math.round(value * 100);
        }

        private void commit() {
            if (!Objects.equals(synced, percent())) {
                send(row, null, percent());
            }
        }
    }
}
