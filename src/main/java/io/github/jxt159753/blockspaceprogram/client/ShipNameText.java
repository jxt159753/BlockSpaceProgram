package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

final class ShipNameText {
    private ShipNameText() {}

    static String fit(ShipNames.Label label, Font font, int width) {
        var full = label.text();
        if (font.width(full) <= width) {
            return full;
        }
        var ending = "…" + label.suffix();
        int remaining = width - font.width(ending);
        if (remaining < 0) {
            return font.plainSubstrByWidth(full, Math.max(0, width - font.width("…"))) + "…";
        }
        return font.plainSubstrByWidth(label.name(), remaining) + ending;
    }

    static Component tooltip(UUID id, Component label) {
        return label.copy().append("\n").append(Component.translatable("ship_name.blockspaceprogram.id", id.toString()));
    }
}
