package io.github.jxt159753.blockspaceprogram.client;

import net.neoforged.neoforge.common.ModConfigSpec;

final class ShipClientConfig {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue SHAKE_ENABLED;
    static final ModConfigSpec.DoubleValue SHAKE_STRENGTH;
    static final ModConfigSpec.BooleanValue CAPTIONS_ENABLED;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("camera");
        SHAKE_ENABLED = builder.comment("Enable camera shake from engines, aerodynamic pressure and ship explosions.")
                .define("shake_enabled", true);
        SHAKE_STRENGTH = builder.comment("Multiplier for camera shake amplitude.")
                .defineInRange("shake_strength", 1.0, 0.0, 2.0);
        builder.pop();
        builder.push("captions");
        CAPTIONS_ENABLED = builder.comment("Show flight milestone captions for the ship you are seated in.")
                .define("enabled", true);
        builder.pop();
        SPEC = builder.build();
    }

    private ShipClientConfig() {}
}
