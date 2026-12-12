package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking.RenameResult;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

final class ShipRenameScreen extends Screen {
    private static final int MAX_WIDTH = 294;
    private static final String KEY = "ship_name.blockspaceprogram.";
    private final OrbitalMapScreen map;
    private final UUID ship;
    private String input;
    private EditBox name;
    private Button confirm;
    private Button clear;
    private Button cancel;
    private boolean pending;
    @Nullable private Component feedback;

    ShipRenameScreen(OrbitalMapScreen map, UUID ship, String currentName) {
        super(Component.translatable(KEY + "rename"));
        this.map = map;
        this.ship = ship;
        input = currentName;
    }

    @Override
    protected void init() {
        int contentWidth = Math.min(MAX_WIDTH, width - 24);
        int left = (width - contentWidth) / 2;
        int top = height / 2 - 29;
        name = addRenderableWidget(new EditBox(font, left, top, contentWidth, 20, getTitle()));
        name.setMaxLength(ShipNames.MAX_INPUT_LENGTH);
        name.setValue(input);
        name.setResponder(value -> {
            input = value;
            feedback = null;
            updateButtons();
        });
        int buttonWidth = (contentWidth - 8) / 3;
        confirm = addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> submit())
                .bounds(left, top + 26, buttonWidth, 20).build());
        clear = addRenderableWidget(Button.builder(Component.translatable(KEY + "clear"), button -> {
            name.setValue("");
            setInitialFocus(name);
        }).bounds(left + buttonWidth + 4, top + 26, buttonWidth, 20).build());
        cancel = addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(left + 2 * (buttonWidth + 4), top + 26, buttonWidth, 20).build());
        updateButtons();
        setInitialFocus(name);
    }

    private void updateButtons() {
        var problem = ShipNames.validate(input).problem();
        if (problem != null) {
            feedback = (problem == ShipNames.Problem.TOO_LONG ? RenameResult.TOO_LONG : RenameResult.INVALID_TEXT).message();
        }
        confirm.active = !pending && problem == null;
        clear.active = !pending && !input.isEmpty();
        cancel.active = !pending;
        name.setEditable(!pending);
    }

    private void submit() {
        if (confirm.active && minecraft.getConnection() != null
                && OrbitalNetworking.supportsShipRename(minecraft.getConnection())) {
            pending = true;
            feedback = null;
            updateButtons();
            OrbitalNetworking.requestShipRename(ship, input);
        }
    }

    boolean receive(UUID id, RenameResult result) {
        if (!pending || !ship.equals(id)) {
            return false;
        }
        pending = false;
        if (result.success()) {
            map.receiveRename(result.message());
            onClose();
        } else {
            feedback = result.message();
            updateButtons();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (name.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            submit();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (!pending) {
            minecraft.setScreen(map);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 45, 0xFFFFFF);
        if (feedback != null) {
            int y = height / 2 + 24;
            for (var line : font.split(feedback, name.getWidth())) {
                graphics.drawString(font, line, (width - font.width(line)) / 2, y, 0xFF877E);
                y += font.lineHeight + 2;
            }
        }
    }
}
