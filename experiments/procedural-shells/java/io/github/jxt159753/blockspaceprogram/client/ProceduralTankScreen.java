package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ProceduralShellNetworking.TankRequest;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

final class ProceduralTankScreen extends Screen {
    private final AssemblyScreen parent;
    private EditBox bottom;
    private EditBox top;
    private EditBox length;
    private Checkbox collision;
    private Button create;

    ProceduralTankScreen(AssemblyScreen parent) {
        super(title());
        this.parent = parent;
    }

    static Component title() {
        return text("tank");
    }

    static boolean available(ClientPacketListener listener) {
        return listener != null && NetworkRegistry.hasChannel(listener, TankRequest.TYPE.id());
    }

    @Override
    protected void init() {
        int x = width / 2 - 95;
        int y = height / 2 - 62;
        bottom = field(x, y, "bottom", "2.5");
        top = field(x, y + 24, "top", "2.5");
        length = field(x, y + 48, "length", "4");
        collision = addRenderableWidget(Checkbox.builder(text("collision"), font).pos(x, y + 75).selected(true).build());
        create = addRenderableWidget(Button.builder(text("create"), button -> create())
                .bounds(x, y + 107, 92, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(x + 99, y + 107, 92, 20).build());
    }

    private EditBox field(int x, int y, String label, String value) {
        var field = new EditBox(font, x + 141, y, 50, 20, text(label));
        field.setMaxLength(5);
        field.setValue(value);
        return addRenderableWidget(field);
    }

    private void create() {
        PacketDistributor.sendToServer(new TankRequest(parent.getMenu().containerId, parse(bottom), parse(top),
                parse(length), collision.selected()));
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var player = minecraft.player;
        if (player == null || player.containerMenu != parent.getMenu()) {
            minecraft.setScreen(null);
            return;
        }
        create.active = player.getAbilities().instabuild && dimensionsValid();
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = width / 2 - 95;
        int y = height / 2 - 62;
        graphics.drawCenteredString(font, getTitle(), width / 2, y - 20, 0xFFFFFF);
        graphics.drawString(font, text("bottom"), x, y + 6, 0xFFFFFF);
        graphics.drawString(font, text("top"), x, y + 30, 0xFFFFFF);
        graphics.drawString(font, text("length"), x, y + 54, 0xFFFFFF);
        graphics.drawString(font, text("step"), x, y + 95, 0xB8CCD8);
    }

    private boolean dimensionsValid() {
        try {
            ProceduralPart.tank(parse(bottom), parse(top), parse(length), collision.selected());
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static int parse(EditBox field) {
        double quarters = Double.parseDouble(field.getValue()) * 4;
        if (quarters != Math.rint(quarters)) {
            throw new IllegalArgumentException("Expected quarter-metre increment");
        }
        return (int) quarters;
    }

    private static Component text(String key) {
        return Component.translatable("procedural_shells.blockspaceprogram." + key);
    }
}