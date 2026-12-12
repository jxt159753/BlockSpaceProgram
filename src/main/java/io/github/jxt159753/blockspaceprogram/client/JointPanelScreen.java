package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.JointControl;
import io.github.jxt159753.blockspaceprogram.assembly.JointNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.JointNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.ShipJoints;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class JointPanelScreen extends ShipPanelScreen {
    private static final int ROW = 19;
    private final DecimalFormat format = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
    private List<ShipJoints.Connection> entries = List.of();
    private int selected, first, rows, controls, hovered = -1;
    private EditBox target, speed, rpm;
    private Button apply, spin;
    private boolean waiting;

    JointPanelScreen(AssembledShipEntity ship) {
        super(ship, Page.JOINTS);
    }

    @Override
    protected void init() {
        super.init();
        rows = Math.max(1, Math.min(8, (height - CONTENT_TOP - 108) / ROW));
        resetReading();
    }

    @Override
    void resetReading() {
        entries = design == null ? List.of() : ShipJoints.connections(design);
        selected = first = 0;
        hovered = -1;
        rebuild();
    }

    @Override void requestReading() {}

    private void send(Action action, int id, double value) {
        if (ShipPanelClient.canControlJoints(ship) && Double.isFinite(value)) {
            PacketDistributor.sendToServer(new JointNetworking.Command(ship.getId(), action, id, value));
        }
    }

    private void send(Action action, double value) {
        send(action, selected + 1, value);
    }

    private EditBox input(int x, int y, int width, double value, String key) {
        var field = new EditBox(font, x, y, width, 16, text(key));
        field.setMaxLength(16);
        field.setValue(format.format(value));
        return addRenderableWidget(field);
    }

    private Button button(Component label, int x, int y, int width, Runnable action) {
        return addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, width, 18).build());
    }

    private void rebuild() {
        rebuildTabs();
        int x = LEFT + 7;
        controls = CONTENT_TOP + ROW * Math.max(1, Math.min(rows, entries.size())) + 4;
        int w = panelWidth - 14;
        int footer = controls + 63;
        int unit = (w - 8) / 5;
        button(text("joint.reset_all"), x, footer, unit, () -> send(Action.RESET_ALL, 0, 0));
        for (int i = 1; i <= 4; i++) {
            int group = i;
            button(text("joint.group", group), x + i * (unit + 2), footer, unit,
                    () -> send(Action.TOGGLE_GROUP, group, 0));
        }
        if (entries.isEmpty()) return;
        var joint = entries.get(selected).joint();
        var state = selected < ship.jointReadings().size() ? ship.jointReadings().get(selected) : null;
        waiting = state == null;
        int cell = w / 3;
        target = input(x + 1, controls + 12, cell - 6, state == null ? joint.target() : state.target(), "joint.target");
        speed = input(x + cell + 1, controls + 12, cell - 6, state == null ? joint.speed() : state.speed(), "joint.speed");
        double initialRpm = state != null && state.rpm() != 0 ? state.rpm() : joint.spinRpm();
        rpm = input(x + 2 * cell + 1, controls + 12, cell - 6, initialRpm == 0
                ? Math.min(1, joint.performance().maxSpeed() / 6) : initialRpm, "joint.rpm");
        rpm.setEditable(joint.bearing());
        rpm.visible = joint.bearing();
        int y = controls + 33;
        apply = button(text("joint.apply"), x, y, unit, () -> {
            send(Action.SPEED, value(speed));
            send(Action.TARGET, value(target));
        });
        button(text("joint.zero"), x + unit + 2, y, unit, () -> send(Action.TARGET, 0));
        button(text("joint.preset"), x + 2 * (unit + 2), y, unit, () -> send(Action.PRESET, 0));
        button(text("joint.stop"), x + 3 * (unit + 2), y, unit, () -> send(Action.STOP, 0));
        spin = button(text("joint.spin"), x + 4 * (unit + 2), y, unit,
                () -> send(Action.SPIN, spinning() ? 0 : value(rpm)));
        spin.visible = joint.bearing();
        validate();
    }

    private boolean spinning() {
        return selected < ship.jointReadings().size() && ship.jointReadings().get(selected).rpm() != 0;
    }

    static double value(EditBox field) {
        try {
            return Double.parseDouble(field.getValue());
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
    }

    private void validate() {
        var profile = entries.get(selected).joint().performance();
        double value = value(target);
        apply.active = Double.isFinite(value) && profile.clampTarget(value) == value && value(speed) > 0
                && value(speed) <= profile.maxSpeed();
        spin.active = spinning() || Math.abs(value(rpm)) * 6 <= profile.maxSpeed();
        spin.setMessage(text(spinning() ? "joint.stop_spin" : "joint.spin"));
    }

    @Override
    void tickPage() {
        if (!ShipPanelClient.canControlJoints(ship)) {
            onClose();
        } else if (!entries.isEmpty()) {
            if (waiting && selected < ship.jointReadings().size()) rebuild();
            validate();
        }
    }

    private int row(double x, double y) {
        if (x < LEFT + 5 || x >= LEFT + panelWidth - 5 || y < CONTENT_TOP || y >= CONTENT_TOP + rows * ROW) return -1;
        int i = first + (int) ((y - CONTENT_TOP) / ROW);
        return i < entries.size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int i = row(x, y);
        if (button == 0 && i >= 0) {
            selected = i;
            rebuild();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (entries.size() <= rows || row(x, y) < 0) return super.mouseScrolled(x, y, dx, dy);
        first = Math.clamp(first - (int) Math.signum(dy), 0, entries.size() - rows);
        return true;
    }

    @Override
    List<Integer> highlightedNodes() {
        return hovered < 0 || design == null ? List.of() : JointControl.activeNodes(design, entries.get(hovered));
    }

    ShipJoints.Connection hoveredJoint() {
        return hovered < 0 || hovered >= entries.size() ? null : entries.get(hovered);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawPanel(graphics, controls + 88);
        hovered = row(mouseX, mouseY);
        int x = LEFT + 7;
        if (entries.isEmpty()) graphics.drawString(font, text("joint.empty"), x, CONTENT_TOP + 3, TEXT_COLOR);
        for (int i = first; i < Math.min(entries.size(), first + rows); i++) {
            int y = CONTENT_TOP + (i - first) * ROW;
            var joint = entries.get(i).joint();
            var kind = JointControl.kind(joint);
            String unit = kind.equals("linear") ? " m" : "°";
            var state = i < ship.jointReadings().size() ? ship.jointReadings().get(i) : null;
            graphics.fill(x - 1, y, LEFT + panelWidth - 6, y + ROW - 1,
                    i == selected ? 0xFF326889 : hovered == i ? 0xFF385167 : 0xFF243346);
            graphics.drawString(font, text("joint." + kind, i + 1), x + 3, y + 5, TEXT_COLOR);
            if (state != null) {
                String goal = state.rpm() != 0 ? format.format(state.rpm()) + " rpm" : format.format(state.target()) + unit;
                String reading = format.format(state.position()) + unit + " → " + goal;
                if (state.locked()) reading = text("joint.locked").getString();
                graphics.drawString(font, reading, LEFT + panelWidth - 11 - font.width(reading), y + 5,
                        state.locked() ? 0xFFFF9555 : state.moving() ? 0xFF84F2CA : TEXT_COLOR);
            }
        }
        if (!entries.isEmpty()) {
            int cell = (panelWidth - 14) / 3;
            graphics.drawString(font, text("joint.target"), x, controls, TEXT_COLOR);
            graphics.drawString(font, text("joint.speed"), x + cell, controls, TEXT_COLOR);
            if (rpm.visible) graphics.drawString(font, text("joint.rpm"), x + 2 * cell, controls, TEXT_COLOR);
            graphics.drawString(font, text("joint.selected", selected + 1, entries.size()), x, controls + 53, 0xFFAFCADE);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
