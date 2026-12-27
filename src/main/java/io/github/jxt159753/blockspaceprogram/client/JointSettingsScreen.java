package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.JointControl;
import io.github.jxt159753.blockspaceprogram.assembly.JointNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.JointPreview;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipJoints;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class JointSettingsScreen extends Screen {
    private final AssemblyScreen parent;
    private final ShipDesign design;
    private final ShipJoints.Connection link;
    private final JointPreview preview;
    private final int revision;
    private final DecimalFormat format = new DecimalFormat("0.#####", DecimalFormatSymbols.getInstance(Locale.ROOT));
    private AssemblyViewport viewport;
    private EditBox target, speed, rpm;
    private Button save;
    private int left, group;
    private boolean spin, orbiting;
    private double shown;

    static boolean open(AssemblyScreen parent, BlockPos block) {
        var game = Minecraft.getInstance();
        if (game.getConnection() == null || !JointNetworking.canEdit(game.getConnection())) return false;
        for (var connection : ShipJoints.connections(parent.getMenu().design())) {
            if (connection.joint().blocks().contains(block)) {
                game.setScreen(new JointSettingsScreen(parent, connection));
                return true;
            }
        }
        return false;
    }

    private JointSettingsScreen(AssemblyScreen parent, ShipJoints.Connection link) {
        super(ShipPanelScreen.text("joint." + JointControl.kind(link.joint()), link.number()));
        this.parent = parent;
        this.design = parent.getMenu().design();
        this.revision = parent.getMenu().revision();
        this.link = link;
        this.preview = new JointPreview(design, link);
        group = link.joint().controlGroup();
        spin = link.joint().spinRpm() != 0;
    }

    private EditBox field(int y, String key, double value, EditBox previous) {
        var field = addRenderableWidget(new EditBox(font, left + 90, y, 75, 16, ShipPanelScreen.text("joint." + key)));
        field.setMaxLength(16);
        field.setValue(previous == null ? format.format(value) : previous.getValue());
        return field;
    }

    @Override
    protected void init() {
        left = width - 178;
        viewport = new AssemblyViewport(6, 7, left - 13, height - 52);
        viewport.showDesign(design, null);
        viewport.preview(preview);
        var joint = link.joint();
        var profile = joint.performance();
        target = field(33, "preset", joint.target(), target);
        speed = field(57, "speed", joint.speed(), speed);
        addRenderableWidget(Button.builder(groupLabel(), button -> {
            group = (group + 1) % 5;
            button.setMessage(groupLabel());
        }).bounds(left + 9, 81, 156, 19).build());
        if (joint.bearing()) {
            addRenderableWidget(Button.builder(spinLabel(), button -> {
                spin = !spin;
                button.setMessage(spinLabel());
                rpm.setEditable(spin);
            }).bounds(left + 9, 105, 156, 19).build());
            rpm = field(130, "rpm", spin ? joint.spinRpm() : Math.min(1, profile.maxSpeed() / 6), rpm);
            rpm.setEditable(spin);
        }

        double min = profile.min().orElse(-180.0);
        double max = profile.max().orElse(180.0);
        var slider = addRenderableWidget(new AbstractSliderButton(6, height - 40, left - 13, 20,
                previewLabel(), max > min ? Math.clamp((shown - min) / (max - min), 0, 1) : 0) {
            @Override protected void updateMessage() { setMessage(previewLabel()); }
            @Override protected void applyValue() {
                shown = min + value * (max - min);
                preview.move(shown);
            }
        });
        slider.active = max > min;
        save = addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> save())
                .bounds(left + 9, height - 31, 75, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(left + 90, height - 31, 75, 20).build());
    }

    private Component previewLabel() {
        return ShipPanelScreen.text("joint.preview", format.format(shown) + (link.joint().performance().kind()
                == io.github.jxt159753.blockspaceprogram.part.JointPerformance.Kind.LINEAR ? " m" : "°"));
    }

    private Component groupLabel() {
        return group == 0 ? ShipPanelScreen.text("joint.ungrouped") : ShipPanelScreen.text("joint.group", group);
    }

    private Component spinLabel() {
        return ShipPanelScreen.text(spin ? "joint.continuous" : "joint.position");
    }

    private void save() {
        PacketDistributor.sendToServer(new JointNetworking.Settings(parent.getMenu().containerId, revision, link.number(),
                JointPanelScreen.value(target), JointPanelScreen.value(speed), group, spin ? JointPanelScreen.value(rpm) : 0));
        onClose();
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int x, int y, float tick) {}

    @Override
    public void render(GuiGraphics graphics, int x, int y, float tick) {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        if (parent.getMenu().revision() != revision) {
            onClose();
            return;
        }
        graphics.fill(0, 0, width, height, 0xFF111721);
        graphics.fill(left, 7, width - 6, height - 7, 0xFF1C283A);
        viewport.render(graphics, viewport.frame(design), design, List.of(), true, null, -1, null, null, null, null, null);
        graphics.drawString(font, title, left + 9, 15, 0xFF7EE0F2);
        graphics.drawString(font, ShipPanelScreen.text("joint.preset"), left + 9, 37, 0xFFE4EEF8);
        graphics.drawString(font, ShipPanelScreen.text("joint.speed"), left + 9, 61, 0xFFE4EEF8);
        if (rpm != null) graphics.drawString(font, "rpm", left + 9, 134, 0xFFE4EEF8);
        var profile = link.joint().performance();
        String range = profile.min().isEmpty() ? "∞" : format.format(profile.min().get()) + " … " + format.format(profile.max().get());
        String unit = JointControl.kind(link.joint()).equals("linear") ? " m" : "°";
        graphics.drawString(font, range + unit + "   ≤ " + format.format(profile.maxSpeed()) + unit + "/s",
                left + 9, 155, 0xFFB0C7DB);
        double preset = JointPanelScreen.value(target);
        double rate = JointPanelScreen.value(speed);
        save.active = Double.isFinite(preset) && profile.clampTarget(preset) == preset && rate > 0 && rate <= profile.maxSpeed()
                && (!spin || JointPanelScreen.value(rpm) != 0 && Math.abs(JointPanelScreen.value(rpm)) * 6 <= profile.maxSpeed());
        if (!preview.collisions().isEmpty()) {
            graphics.drawString(font, ShipPanelScreen.text("joint.overlap", preview.collisions().size()), 8, height - 15, 0xFFFF6565);
        }
        super.render(graphics, x, y, tick);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 1 && x < left && y < height - 44) return orbiting = true;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!orbiting) return super.mouseDragged(x, y, button, dx, dy);
        viewport.orbit(dx, dy);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 1) orbiting = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= left) return super.mouseScrolled(x, y, dx, dy);
        viewport.zoom(dy);
        return true;
    }
}
