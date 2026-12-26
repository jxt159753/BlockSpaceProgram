package io.github.jxt159753.blockspaceprogram.client;

import net.neoforged.neoforge.common.ModConfigSpec;

final class ShipClientConfig {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue SHAKE_ENABLED;
    static final ModConfigSpec.DoubleValue SHAKE_STRENGTH;
    static final ModConfigSpec.BooleanValue CAPTIONS_ENABLED;
    static final ModConfigSpec.BooleanValue FLIGHT_INSTRUMENTS;
    static final ModConfigSpec.EnumValue<FlightHudDetail> HUD_DETAIL;
    static final ModConfigSpec.DoubleValue NIGHT_SIDE_BRIGHTNESS;
    static final ModConfigSpec.DoubleValue ENCOUNTER_PERIAPSIS_RATIO;
    static final ModConfigSpec.BooleanValue WORLD_TANK_SHELLS;
    static final ModConfigSpec.BooleanValue WORLD_NOSE_SHELLS;
    static final ModConfigSpec.BooleanValue WORLD_HEAT_SHIELDS;
    static final ModConfigSpec.BooleanValue WORLD_FAIRINGS;
    static final ModConfigSpec.DoubleValue FAIRING_CUTAWAY_DISTANCE;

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
        builder.translation("configuration.blockspaceprogram.hud").push("hud");
        FLIGHT_INSTRUMENTS = builder.comment("Show the attitude sphere at the bottom center and flight instruments on both sides. Turn off to use centered text.")
                .translation("configuration.blockspaceprogram.hud.flight_instruments")
                .define("flight_instruments", true);
        HUD_DETAIL = builder.comment("Flight instrument detail. Use the HUD detail key while aboard to cycle modes.")
                .translation("configuration.blockspaceprogram.hud.detail")
                .defineEnum("detail", FlightHudDetail.FULL);
        builder.pop();
        builder.translation("configuration.blockspaceprogram.orbit_map").push("orbit_map");
        NIGHT_SIDE_BRIGHTNESS = builder
                .comment("Minimum brightness of a celestial body's unlit surface in the orbital map.")
                .translation("configuration.blockspaceprogram.orbit_map.night_side_brightness")
                .defineInRange("night_side_brightness", 0.15, 0.0, 1.0);
        ENCOUNTER_PERIAPSIS_RATIO = builder
                .comment("Target periapsis altitude for a Hohmann encounter, as a fraction of the body's radius.")
                .translation("configuration.blockspaceprogram.orbit_map.encounter_periapsis_ratio")
                .defineInRange("encounter_periapsis_ratio", 0.25, 0.05, 2.0);
        builder.pop();
        builder.push("smooth_tanks");
        WORLD_TANK_SHELLS = builder.comment("Show smooth tank shells on unassembled blocks in the world.")
                .define("world_shells", true);
        builder.pop();
        builder.push("nose_cones");
        WORLD_NOSE_SHELLS = builder.comment("Fit world nose cones to the hull below them. When disabled, show a small nose cone inside each block.")
                .define("world_shells", true);
        builder.pop();
        builder.push("heat_shields");
        WORLD_HEAT_SHIELDS = builder.comment("Fit world heat shields to the hull above them. When disabled, show a thin plate inside each block.")
                .define("world_shells", true);
        builder.pop();
        builder.translation("configuration.blockspaceprogram.fairings").push("fairings");
        WORLD_FAIRINGS = builder.comment("Show envelope fairings while building in the world.")
                .translation("key.blockspaceprogram.world_fairings")
                .define("world_shells", true);
        FAIRING_CUTAWAY_DISTANCE = builder.comment("Hide the near lobe within this distance of the fairing bounds, in metres. Zero disables cutaways.")
                .translation("configuration.blockspaceprogram.fairings.cutaway_distance")
                .defineInRange("cutaway_distance", 8.0, 0.0, 64.0);
        builder.pop();
        SPEC = builder.build();
    }

    private ShipClientConfig() {}
}
