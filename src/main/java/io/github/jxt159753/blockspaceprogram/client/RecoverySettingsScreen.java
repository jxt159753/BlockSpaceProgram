package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Action;
import io.github.jxt159753.blockspaceprogram.assembly.RecoveryPlan;
import io.github.jxt159753.blockspaceprogram.assembly.RecoveryPlan.Target;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Edits the same command node for a table, a hull preview or a stacked launch. */
final class RecoverySettingsScreen extends Screen {
    private final AssemblyScreen parent;
    private final RecoveryPlan.Section section;
    private final ShipDesign design;
    private final int revision;
    private Target target;
    private EditBox fuel;
    private Button save;
    private int reserve;
    private double deltaV;

    RecoverySettingsScreen(AssemblyScreen parent, RecoveryPlan.Section section) {
        super(text("title", section.command() + 1));
        this.parent = parent;
        this.section = section;
        revision = parent.getMenu().revision();
        design = parent.getMenu().design();
        var plan = design.nodes().get(section.command()).recovery();
        target = plan.target();
        reserve = plan.reserveKg();
    }

    @Override
    protected void init() {
        int x = width / 2 - 104, y = height / 2 - 68;
        addRenderableWidget(Button.builder(label(target), button -> {
            target = switch (target) {
                case NONE -> Target.HOME;
                case HOME -> Target.DOWNRANGE;
                case DOWNRANGE -> Target.NONE;
            };
            button.setMessage(label(target));
            update();
        }).bounds(x, y + 21, 208, 20).build());
        var previous = fuel == null ? Integer.toString(reserve) : fuel.getValue();
        fuel = addRenderableWidget(new EditBox(font, x + 124, y + 49, 83, 16, text("fuel")));
        fuel.setMaxLength(10);
        fuel.setFilter(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        fuel.setValue(previous);
        save = addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> save())
                .bounds(x, y + 111, 101, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(x + 107, y + 111, 101, 20).build());
        fuel.setResponder(value -> update());
        update();
    }

    private void update() {
        boolean enabled = target != Target.NONE;
        fuel.setEditable(enabled);
        long kg = fuel.getValue().isEmpty() ? -1 : Long.parseLong(fuel.getValue());
        save.active = !enabled || kg >= 0 && kg <= section.capacity();
        reserve = enabled && save.active ? (int) kg : 0;
        deltaV = section.deltaV(design, reserve);
    }

    private void save() {
        if (save.active && parent.getMenu().revision() == revision) {
            var action = switch (target) {
                case NONE -> Action.RECOVERY_NONE;
                case HOME -> Action.RECOVERY_HOME;
                case DOWNRANGE -> Action.RECOVERY_DOWNRANGE;
            };
            parent.edit(action, section.command(), reserve);
        }
        onClose();
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        if (parent.getMenu().revision() != revision) {
            onClose();
            return;
        }
        int x = width / 2 - 104, y = height / 2 - 68;
        graphics.fill(0, 0, width, height, 0xFF111721);
        graphics.fill(x - 10, y - 6, x + 218, y + 141, 0xFF1C283A);
        graphics.drawString(font, title, x, y + 4, 0xFF7EE0F2);
        graphics.drawString(font, text("fuel"), x, y + 53, 0xFFE4EEF8);
        graphics.drawString(font, text("range", section.capacity()), x, y + 73, save.active ? 0xFFABBED1 : 0xFFFF896A);
        graphics.drawString(font, text("delta_v", Math.round(deltaV)), x, y + 89, 0xFFACDDFF);
        super.render(graphics, mouseX, mouseY, tick);
    }

    @Override public void renderBackground(GuiGraphics graphics, int x, int y, float tick) {}

    static Component label(Target target) {
        return text(target.getSerializedName());
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram.recovery." + key, args);
    }
}
