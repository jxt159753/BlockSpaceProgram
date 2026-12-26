package io.github.jxt159753.blockspaceprogram.client;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;

enum FlightHudDetail implements TranslatableEnum {
    FULL, COMPACT, MINIMAL;

    @Override
    public Component getTranslatedName() {
        return Component.translatable("flight.blockspaceprogram.hud_detail." + name().toLowerCase(Locale.ROOT));
    }

    FlightHudDetail advance(int presses) {
        var modes = values();
        return modes[(ordinal() + presses) % modes.length];
    }

    boolean showsDial(boolean pilot) {
        return pilot && this != MINIMAL;
    }

    TapeRows rows(double horizontalSpeed, double heightAboveGround, double dynamicPressure) {
        return new TapeRows(this == FULL && Double.isFinite(horizontalSpeed), this != MINIMAL,
                this != MINIMAL && Double.isFinite(heightAboveGround), this == FULL && Double.isFinite(dynamicPressure));
    }

    record TapeRows(boolean horizontal, boolean vertical, boolean ground, boolean pressure) {
        int speedHeight() {
            return height(horizontal, vertical);
        }

        int altitudeHeight() {
            return height(ground, pressure);
        }

        private static int height(boolean first, boolean second) {
            return 32 + (first ? 12 : 0) + (second ? 12 : 0);
        }
    }
}
