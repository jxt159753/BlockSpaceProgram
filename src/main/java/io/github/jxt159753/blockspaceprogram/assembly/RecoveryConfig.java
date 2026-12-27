package io.github.jxt159753.blockspaceprogram.assembly;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Read a consistent set of gains when a stage separates. */
final class RecoveryConfig {
    final ModConfigSpec.IntValue maxActive;
    private final ModConfigSpec.DoubleValue separationSeconds;
    private final ModConfigSpec.DoubleValue returnError;
    private final ModConfigSpec.DoubleValue returnTilt;
    private final ModConfigSpec.DoubleValue ignitionError;
    private final ModConfigSpec.DoubleValue returnReserve;
    private final ModConfigSpec.DoubleValue returnGain;
    private final ModConfigSpec.DoubleValue trimStart;
    private final ModConfigSpec.DoubleValue trimStop;
    private final ModConfigSpec.DoubleValue trimTilt;
    private final ModConfigSpec.DoubleValue coastLookahead;
    private final ModConfigSpec.DoubleValue entryPressure;
    private final ModConfigSpec.DoubleValue entryCutoff;
    private final ModConfigSpec.DoubleValue entryReserve;
    private final ModConfigSpec.DoubleValue landingMargin;
    private final ModConfigSpec.DoubleValue brakingLimit;
    private final ModConfigSpec.DoubleValue approachHeight;
    private final ModConfigSpec.DoubleValue landingTilt;
    private final ModConfigSpec.DoubleValue turnSeconds;
    private final ModConfigSpec.DoubleValue legsHeight;
    private final ModConfigSpec.DoubleValue brakeHeight;
    private final ModConfigSpec.DoubleValue levelHeight;
    private final ModConfigSpec.DoubleValue touchdownSpeed;
    private final ModConfigSpec.DoubleValue positionGain;
    private final ModConfigSpec.DoubleValue horizontalGain;
    private final ModConfigSpec.DoubleValue verticalGain;
    private final ModConfigSpec.DoubleValue flareGain;
    private final ModConfigSpec.DoubleValue timeoutSeconds;

    RecoveryConfig(ModConfigSpec.Builder builder) {
        var defaults = BoosterRecovery.Tuning.DEFAULT;
        maxActive = builder.comment("Concurrent recovering ships per dimension. Zero disables automatic recovery.")
                .defineInRange("max_active", 4, 0, Integer.MAX_VALUE);
        separationSeconds = builder.comment("Coast after separation in seconds.")
                .defineInRange("separation_seconds", defaults.separationSeconds(), 0.0, 60.0);
        returnError = builder.comment("End the first boost-back burn within this impact error in metres.")
                .defineInRange("return_error", defaults.returnError(), 1.0, 2000.0);
        returnTilt = builder.comment("Boost-back tilt from vertical in degrees.")
                .defineInRange("return_tilt", defaults.returnTilt(), 1.0, 89.0);
        ignitionError = builder.comment("Maximum pointing error for boost-back ignition in degrees.")
                .defineInRange("ignition_error", defaults.ignitionError(), 0.1, 45.0);
        returnReserve = builder.comment("Fraction of reserved propellant to retain after boost-back.")
                .defineInRange("return_reserve", defaults.returnReserve(), 0.0, 1.0);
        returnGain = builder.comment("Horizontal velocity correction per second during boost-back.")
                .defineInRange("return_gain", defaults.returnGain(), 0.01, 10.0);
        trimStart = builder.comment("Correct again above this impact error in metres at apogee.")
                .defineInRange("trim_start", defaults.trimStart(), 0.0, 1000.0);
        trimStop = builder.comment("End the correction within this impact error in metres.")
                .defineInRange("trim_stop", defaults.trimStop(), 0.0, 1000.0);
        trimTilt = builder.comment("Maximum coast correction from retrograde in degrees.")
                .defineInRange("trim_tilt", defaults.trimTilt(), 0.0, 45.0);
        coastLookahead = builder.comment("Seconds of free fall after apogee used to anticipate the descent direction while coasting.")
                .defineInRange("coast_lookahead_seconds", defaults.coastLookahead(), 0.0, 10.0);
        entryPressure = builder.comment("Dynamic pressure for entry ignition in Pa.")
                .defineInRange("entry_pressure", defaults.entryPressure(), 0.0, 10000000.0);
        entryCutoff = builder.comment("Dynamic pressure for entry cutoff in Pa.")
                .defineInRange("entry_cutoff", defaults.entryCutoff(), 0.0, 10000000.0);
        entryReserve = builder.comment("Fraction of reserved propellant to retain after the entry burn.")
                .defineInRange("entry_reserve", defaults.entryReserve(), 0.0, 1.0);
        landingMargin = builder.comment("Multiplier on the vertical stopping distance.")
                .defineInRange("landing_margin", defaults.landingMargin(), 1.0, 10.0);
        approachHeight = builder.comment("Maximum height to start a gentler final approach in metres.")
                .defineInRange("approach_height", defaults.approachHeight(), 0.0, 10000.0);
        brakingLimit = builder.comment("Approach deceleration limit in local g, leaving time to level.")
                .defineInRange("braking_limit", defaults.brakingLimit(), 0.1, 20.0);
        landingTilt = builder.comment("Maximum landing tilt from vertical in degrees.")
                .defineInRange("landing_tilt", defaults.landingTilt(), 0.0, 60.0);
        turnSeconds = builder.comment("Time reserved for turning upright during horizontal braking in seconds.")
                .defineInRange("turn_seconds", defaults.turnSeconds(), 0.0, 10.0);
        legsHeight = builder.comment("Deploy landing legs below this clearance in metres on descent.")
                .defineInRange("legs_height", defaults.legsHeight(), 0.0, 10000.0);
        brakeHeight = builder.comment("Prioritize horizontal braking below this clearance in metres.")
                .defineInRange("brake_height", defaults.brakeHeight(), 0.0, 1000.0);
        levelHeight = builder.comment("Return upright below this clearance in metres.")
                .defineInRange("level_height", defaults.levelHeight(), 0.1, 1000.0);
        touchdownSpeed = builder.comment("Target vertical touchdown speed in metres per second.")
                .defineInRange("touchdown_speed", defaults.touchdownSpeed(), 0.1, 10.0);
        positionGain = builder.comment("Horizontal velocity command per metre of position error.")
                .defineInRange("position_gain", defaults.positionGain(), 0.0, 10.0);
        horizontalGain = builder.comment("Positioning and braking acceleration per metre per second of lateral velocity error.")
                .defineInRange("horizontal_gain", defaults.horizontalGain(), 0.0, 10.0);
        verticalGain = builder.comment("Vertical acceleration per metre per second of descent rate error.")
                .defineInRange("vertical_gain", defaults.verticalGain(), 0.1, 20.0);
        flareGain = builder.comment("Maximum increase in target vertical speed per metre of clearance near touchdown.")
                .defineInRange("flare_gain", defaults.flareGain(), 0.1, 10.0);
        timeoutSeconds = builder.comment("Maximum flight time before releasing the recovery ticket in seconds.")
                .defineInRange("timeout_seconds", defaults.timeoutSeconds(), 10.0, 3600.0);
    }

    BoosterRecovery.Tuning tuning() {
        return new BoosterRecovery.Tuning(separationSeconds.get(), returnError.get(), returnTilt.get(), ignitionError.get(), returnReserve.get(),
                returnGain.get(), trimStart.get(), trimStop.get(), trimTilt.get(), coastLookahead.get(),
                entryPressure.get(), entryCutoff.get(), entryReserve.get(), landingMargin.get(), brakingLimit.get(),
                approachHeight.get(), landingTilt.get(), turnSeconds.get(), legsHeight.get(), brakeHeight.get(),
                levelHeight.get(), touchdownSpeed.get(), positionGain.get(), horizontalGain.get(),
                verticalGain.get(), flareGain.get(), timeoutSeconds.get());
    }
}
