package io.github.jxt159753.blockspaceprogram.experiment.fueltank;

import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum TankShape implements StringRepresentable {
    SQUARE, ROUNDED;

    TankShape opposite() {
        return this == SQUARE ? ROUNDED : SQUARE;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
