package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.facility.FacilityConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.Nullable;

public final class ShipServerConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REQUIRE_JETPACK;
    public static final ModConfigSpec.DoubleValue VACUUM_DAMAGE;
    public static final int DEFAULT_OXYGEN_SECONDS = 600;
    public static final ModConfigSpec.IntValue OXYGEN_CAPACITY_SECONDS;
    public static final ModConfigSpec.IntValue OXYGEN_REFILL_PER_SECOND;
    public static final ModConfigSpec.DoubleValue JETPACK_CAPACITY;
    public static final ModConfigSpec.DoubleValue JETPACK_FLIGHT_POWER;
    public static final ModConfigSpec.DoubleValue JETPACK_CHARGE_POWER;
    public static final ModConfigSpec.DoubleValue JETPACK_MAX_GRAVITY;
    public static final ModConfigSpec.DoubleValue JOULES_PER_FE;
    public static final FacilityConfig FACILITY;
    public static final ModConfigSpec.BooleanValue WEB_PREVIEW_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> WEB_PREVIEW_ADDRESS;
    public static final ModConfigSpec.IntValue WEB_PREVIEW_PORT;
    public static final ModConfigSpec.EnumValue<WebPreviewScope> WEB_PREVIEW_VISIBILITY;
    public static final ModConfigSpec.IntValue WEB_PREVIEW_MAX_CONNECTIONS;
    static final ModConfigSpec.IntValue MAX_DEBRIS;
    static final ModConfigSpec.IntValue DISTANCE;
    static final ModConfigSpec.IntValue LIFETIME;
    static final ModConfigSpec.DoubleValue TARGET_RADIUS;
    static final RecoveryConfig RECOVERY;
    static final ModConfigSpec.IntValue MAX_REMOTE_SHIPS;
    public static final ModConfigSpec.DoubleValue COMMAND_POD_WHEEL_TORQUE;
    public static final ModConfigSpec.DoubleValue COMMAND_POD_WHEEL_POWER;
    static final ModConfigSpec.DoubleValue ATTITUDE_STOP_DEGREES;
    static final ModConfigSpec.DoubleValue ATTITUDE_RATE_CAP_DEGREES_PER_SECOND;
    static final ModConfigSpec.DoubleValue MANEUVER_IGNITION_DEGREES;
    static final ModConfigSpec.DoubleValue MANEUVER_BURN_DEGREES;
    static final ModConfigSpec.DoubleValue MANEUVER_RCS_MAX_SECONDS;
    static final ModConfigSpec.DoubleValue MANEUVER_RCS_TOLERANCE;
    static final ModConfigSpec.DoubleValue THROTTLE_TAP_STEP;
    static final ModConfigSpec.DoubleValue THROTTLE_HOLD_DELAY_SECONDS;
    static final ModConfigSpec.DoubleValue THROTTLE_HOLD_RATE;
    static final ModConfigSpec.DoubleValue FUEL_TRANSFER_RATE;
    static final ModConfigSpec.DoubleValue IMPACT_PENETRATION_SECONDS;
    static final ModConfigSpec.DoubleValue MAX_GROUND_IMPACT_RADIUS;
    static final ModConfigSpec.DoubleValue CARRY_MAX_ACCELERATION;
    static final ModConfigSpec.DoubleValue CARRY_MAX_SPEED;
    static final ModConfigSpec.DoubleValue CARRY_MAX_HEIGHT;
    private static final ModConfigSpec.ConfigValue<String> LAUNCH_POWER;
    static final ModConfigSpec.DoubleValue GROUND_CHARGE_POWER;
    private static final ModConfigSpec.ConfigValue<String> LAUNCH_FUEL;
    static final ModConfigSpec.DoubleValue FUELING_RATE;

    public static final ModConfigSpec.BooleanValue ALLOW_RETURN_HOME;
    public static final ModConfigSpec.BooleanValue ALLOW_REMOTE_CONTROL;
    static final int DEFAULT_MAX_HULL_BLOCKS = 8192;
    public static final ModConfigSpec.IntValue MAX_HULL_BLOCKS;
    static final ModConfigSpec.DoubleValue ORBITAL_EDIT_BUDGET;
    static final ModConfigSpec.IntValue STORAGE_TANK_CAPACITY;
    static final ModConfigSpec.IntValue STORAGE_TANK_MAX_HEIGHT;
    static final int DEFAULT_MAX_JOINTS = 16;
    static final ModConfigSpec.IntValue MAX_JOINTS;
    static final ModConfigSpec.DoubleValue AERO_TORQUE_MULTIPLIER;
    static final ModConfigSpec.DoubleValue DEFAULT_HEAT_RESISTANCE;
    static final ModConfigSpec.BooleanValue EXPLOSION_DAMAGE_ENTITIES;
    static final ModConfigSpec.BooleanValue EXPLOSION_BREAK_BLOCKS;
    static final ModConfigSpec.DoubleValue DOCK_DISTANCE;
    static final ModConfigSpec.DoubleValue DOCK_ANGLE;
    static final ModConfigSpec.DoubleValue DOCK_SPEED;
    static final ModConfigSpec.DoubleValue SOFT_CAPTURE_DISTANCE;
    static final ModConfigSpec.DoubleValue SOFT_CAPTURE_ANGLE;
    static final ModConfigSpec.DoubleValue SOFT_CAPTURE_SPEED;
    static final ModConfigSpec.DoubleValue SOFT_CAPTURE_SECONDS;
    static final ModConfigSpec.IntValue MAX_MERGED_PARTS;
    static final ModConfigSpec.IntValue MAX_MERGED_HULL_NODES;
    static final ModConfigSpec.IntValue MAX_MERGED_HULL_BLOCKS;
    static final ModConfigSpec.IntValue MAX_MERGED_LENGTH;
    static final ModConfigSpec.IntValue MAX_MERGED_STAGES;
    private static final ModConfigSpec.DoubleValue ORBIT_ENTRY_DISTANCE;
    private static final ModConfigSpec.DoubleValue ORBIT_EXIT_DISTANCE;
    private static final ModConfigSpec.DoubleValue ORBIT_ENTRY_SPEED;
    private static final ModConfigSpec.IntValue BATCH_BUILD_MIN_HULL_BLOCKS;
    static final ModConfigSpec.DoubleValue BUILD_BUDGET_MILLIS;
    private static final ModConfigSpec.ConfigValue<String> STAR_SYSTEM_SPACING;
    private static final ModConfigSpec.ConfigValue<String> STAR_SYSTEM_SHAPE;
    private static final ModConfigSpec.ConfigValue<String> STAR_SYSTEM_SEED;
    private static final ModConfigSpec.ConfigValue<Integer> MOTHER_PLANET_SURFACE_MAP_WIDTH;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("debris");
        MAX_DEBRIS = builder.comment("Maximum debris bodies per dimension. Oldest debris is removed first.")
                .defineInRange("maxCount", 32, 0, Integer.MAX_VALUE);
        DISTANCE = builder.comment("When players are in the dimension, remove debris farther than this many blocks from them.",
                        "0 disables this rule.")
                .defineInRange("distance", 256, 0, Integer.MAX_VALUE);
        LIFETIME = builder.comment("Maximum age of debris in seconds of game time. 0 disables this rule.")
                .defineInRange("lifetimeSeconds", 300, 0, Integer.MAX_VALUE);
        builder.pop();
        builder.push("recovery");
        RECOVERY = new RecoveryConfig(builder);
        TARGET_RADIUS = builder.comment("Maximum horizontal distance from the predicted impact to a landing target in metres.")
                .defineInRange("target_radius", 2_000.0, 0.0, Double.MAX_VALUE);
        builder.pop();
        builder.push("flight");
        LAUNCH_POWER = builder.comment("New batteries start full or require charging, including command seats and probe cores.")
                .define("launch_power", "full", ShipServerConfig::launchPolicy);
        LAUNCH_FUEL = builder.comment("New tanks start full or require launch pad supply.")
                .define("launch_fuel", "full", ShipServerConfig::launchPolicy);
        FUELING_RATE = builder.comment("Combined launch pad throughput in kg per second per connected pad.")
                .defineInRange("fueling_rate", 50.0, 0.0, 1.0e9);
        MAX_REMOTE_SHIPS = builder.comment("Maximum ships kept loaded by a remote flight controller per dimension.")
                .defineInRange("maxRemoteShips", 8, 0, Integer.MAX_VALUE);
        COMMAND_POD_WHEEL_TORQUE = builder.comment("Reaction wheel torque per intact node with a command seat, in newton-metres.")
                .defineInRange("command_pod_wheel_torque", 4_000.0, 0.0, Double.MAX_VALUE);
        COMMAND_POD_WHEEL_POWER = builder.comment("Reaction wheel power at full output per intact node with a command seat, in watts.")
                .defineInRange("command_pod_wheel_power", 200.0, 0.0, Double.MAX_VALUE);
        ATTITUDE_STOP_DEGREES = builder.comment("Braking angle budget for assisted attitude input, in degrees.")
                .defineInRange("attitude_stop_degrees", 10.0, 0.1, 180.0);
        ATTITUDE_RATE_CAP_DEGREES_PER_SECOND = builder.comment("Maximum assisted angular speed, in degrees per second.")
                .defineInRange("attitude_rate_cap_degrees_per_second", 30.0, 0.1, 180.0);
        MANEUVER_IGNITION_DEGREES = builder.comment("Maximum nose error to ignite or resume an automatic maneuver, in degrees (0 to 180).")
                .defineInRange("maneuver_ignition_degrees", 2.0, 0.0, 180.0);
        MANEUVER_BURN_DEGREES = builder.comment("Nose error above which an automatic maneuver pauses, in degrees (0 to 180).",
                        "The effective value is at least maneuver_ignition_degrees.")
                .defineInRange("maneuver_burn_degrees", 5.0, 0.0, 180.0);
        MANEUVER_RCS_MAX_SECONDS = builder.comment("Maximum estimated burn duration for an RCS-only maneuver.",
                        "Set to 0 to use RCS only for residual correction.")
                .defineInRange("maneuver_rcs_max_seconds", 20.0, 0.0, 300.0);
        MANEUVER_RCS_TOLERANCE = builder.comment("Remaining velocity change at which an RCS maneuver ends, in metres per second.")
                .defineInRange("maneuver_rcs_tolerance", 0.05, 0.005, 1.0);
        THROTTLE_TAP_STEP = builder.comment("Throttle fraction added or removed with each press, from 0 to 1.")
                .defineInRange("throttle_tap_step", 0.01, 0.0, 1.0);
        THROTTLE_HOLD_DELAY_SECONDS = builder.comment("Game seconds before a held throttle key repeats, from 0 to 5.")
                .defineInRange("throttle_hold_delay_seconds", 0.25, 0.0, 5.0);
        THROTTLE_HOLD_RATE = builder.comment("Throttle fraction added or removed per game second after the hold delay, from 0 to 10.")
                .defineInRange("throttle_hold_rate", 0.5, 0.0, 10.0);
        FUEL_TRANSFER_RATE = builder.comment("Manual fuel transfer rate in kilograms per game second.")
                .defineInRange("fuel_transfer_rate", 100.0, 0.01, Double.MAX_VALUE);
        IMPACT_PENETRATION_SECONDS = builder.comment("Multiply excess normal impact speed by this many seconds to get penetration depth in metres.",
                        "Also scales the spread of hard ground impacts. 0 limits damage to the directly struck nodes.")
                .defineInRange("impact_penetration_seconds", 0.1, 0.0, 1.0);
        MAX_GROUND_IMPACT_RADIUS = builder.comment("Maximum spread in metres when a ground impact exceeds resistance by more than 10 m/s.",
                        "0 disables the extra ship damage and larger flash, keeping normal penetration.")
                .defineInRange("max_ground_impact_radius", 12.0, 0.0, 64.0);
        ALLOW_RETURN_HOME = builder.comment("Allow players in orbital space or on another celestial body to return to their respawn point.")
                .define("allow_return_home", true);
        ALLOW_REMOTE_CONTROL = builder.comment("Allow eligible players to take remote control of ships with a working probe core.")
                .define("allow_remote_control", true);
        builder.pop();
        builder.push("eva");
        VACUUM_DAMAGE = builder.comment("Damage per second in Survival when the suit is incomplete or out of oxygen in vacuum. Set to 0 to disable damage.")
                .defineInRange("vacuum_damage", 2.0, 0.0, 1000.0);
        OXYGEN_CAPACITY_SECONDS = builder.comment("Seconds of oxygen in a full spacesuit jacket.")
                .defineInRange("oxygen_capacity_seconds", DEFAULT_OXYGEN_SECONDS, 1, 86400);
        OXYGEN_REFILL_PER_SECOND = builder.comment("Seconds of oxygen replenished each second while wearing the jacket in air or in a ship seat.")
                .defineInRange("oxygen_refill_per_second", 10, 1, 86400);
        REQUIRE_JETPACK = builder.comment("Require a powered jetpack outside a ship in orbital space.")
                .define("require_jetpack", true);
        JETPACK_CAPACITY = builder.comment("Jetpack energy capacity in joules.")
                .defineInRange("jetpack_capacity", 36000.0, 1.0, 1.0e12);
        JETPACK_FLIGHT_POWER = builder.comment("Jetpack power draw in watts while flying.")
                .defineInRange("jetpack_flight_power", 120.0, 0.0, 1.0e9);
        JETPACK_CHARGE_POWER = builder.comment("Jetpack charge rate in watts, including FE input.")
                .defineInRange("jetpack_charge_power", 400.0, 0.0, 1.0e9);
        JETPACK_MAX_GRAVITY = builder.comment("Maximum surface gravity for jetpack flight, in m/s^2.")
                .defineInRange("jetpack_max_gravity", 2.0, 0.0, 1.0e6);
        builder.pop();
        builder.push("power");
        GROUND_CHARGE_POWER = builder.comment("Maximum charging power in watts per ground power port.")
                .defineInRange("ground_charge_power", 5_000.0, 0.0, 1.0e9);
        JOULES_PER_FE = builder.comment("Energy in joules supplied by one Forge Energy unit.")
                .defineInRange("joules_per_fe", 1.0, 1.0e-6, 1.0e9);
        builder.pop();
        builder.push("wrench");
        CARRY_MAX_ACCELERATION = builder.comment("Maximum acceleration when carrying a ship, in metres per second squared.")
                .defineInRange("carry_max_acceleration", 10.0, 0.1, 100.0);
        CARRY_MAX_SPEED = builder.comment("Maximum carrying speed in metres per second.")
                .defineInRange("carry_max_speed", 5.0, 0.1, 32.0);
        CARRY_MAX_HEIGHT = builder.comment("Maximum target height above the initial grab point, in metres.")
                .defineInRange("carry_max_height", 16.0, 0.0, 32.0);
        builder.pop();
        builder.push("hull");
        MAX_HULL_BLOCKS = builder.comment("Maximum blocks in a connected hull, fuel tank group, or the square bounding a heat shield.")
                .defineInRange("maxBlocks", DEFAULT_MAX_HULL_BLOCKS, 1, Integer.MAX_VALUE);
        builder.pop();
        builder.push("orbital_edit");
        ORBITAL_EDIT_BUDGET = builder.comment("Milliseconds per server tick for committing ready hull edits.",
                        "A single node batch is atomic and may take longer than this budget.")
                .defineInRange("tick_budget_ms", 5.0, 0.1, 50.0);
        builder.pop();
        builder.push("storage_tank");
        STORAGE_TANK_CAPACITY = builder.comment("Ground fuel tank capacity per block, in millibuckets.")
                .defineInRange("capacity_per_block", 8_000, 1, Integer.MAX_VALUE
                        / (StorageTankLayout.MAX_WIDTH * StorageTankLayout.MAX_WIDTH * StorageTankLayout.MAX_HEIGHT));
        STORAGE_TANK_MAX_HEIGHT = builder.comment("Maximum height of a ground fuel tank, in blocks.")
                .defineInRange("max_height", 32, 1, StorageTankLayout.MAX_HEIGHT);
        builder.pop();

        builder.push("joints");
        MAX_JOINTS = builder.comment("Maximum active connections per ship, after combining coaxial joints.")
                .defineInRange("max_joints", DEFAULT_MAX_JOINTS, 0, ShipDesign.MAX_MERGED_HULL_NODES - 1);
        builder.pop();
        builder.push("aerodynamics");
        AERO_TORQUE_MULTIPLIER = builder.comment("Scale drag torque from the center of pressure.")
                .defineInRange("torque_multiplier", 1.0, 0.0, 1.0);
        builder.pop();
        builder.push("reentry");
        DEFAULT_HEAT_RESISTANCE = builder.comment("Heat resistance in kelvins for nodes without a configured value.")
                .defineInRange("default_heat_resistance", 650.0, 1.0, Double.MAX_VALUE);
        builder.pop();
        builder.push("explosions");
        EXPLOSION_DAMAGE_ENTITIES = builder.comment("Allow ship explosions to damage nearby entities, including crew.")
                .define("damage_entities", false);
        EXPLOSION_BREAK_BLOCKS = builder.comment("Allow ship explosions to destroy terrain outside Sable sub-levels using TNT drop rules.")
                .define("break_blocks", false);
        builder.pop();
        builder.push("docking");
        DOCK_DISTANCE = builder.comment("Maximum distance between docking port centers in metres.")
                .defineInRange("captureDistance", 0.25, 0.01, 2.0);
        DOCK_ANGLE = builder.comment("Maximum angular error from a square docking alignment in degrees.")
                .defineInRange("captureAngle", 8.0, 0.1, 45.0);
        DOCK_SPEED = builder.comment("Maximum relative speed of the docking port centers in metres per second.")
                .defineInRange("captureSpeed", 0.5, 0.01, 5.0);
        SOFT_CAPTURE_DISTANCE = builder.comment("Maximum distance between port centers for soft capture in metres. 0 disables soft capture.")
                .defineInRange("softCaptureDistance", 1.0, 0.0, 4.0);
        SOFT_CAPTURE_ANGLE = builder.comment("Maximum angular error from a square docking alignment for soft capture in degrees.")
                .defineInRange("softCaptureAngle", 15.0, 0.0, 45.0);
        SOFT_CAPTURE_SPEED = builder.comment("Maximum relative speed of the port centers before and during soft capture in metres per second.")
                .defineInRange("softCaptureSpeed", 1.0, 0.01, 5.0);
        SOFT_CAPTURE_SECONDS = builder.comment("Maximum time to pull a pair of docking ports together in physics seconds.")
                .defineInRange("softCaptureSeconds", 2.0, 0.5, 10.0);
        MAX_MERGED_PARTS = builder.comment("Maximum number of parts after docking.")
                .defineInRange("maxMergedParts", 72, ShipDesign.MAX_PARTS, ShipDesign.MAX_MERGED_PARTS);
        MAX_MERGED_HULL_NODES = builder.comment("Maximum number of hull nodes after docking.")
                .defineInRange("maxMergedHullNodes", 54, ShipDesign.MAX_HULL_NODES, ShipDesign.MAX_MERGED_HULL_NODES);
        MAX_MERGED_HULL_BLOCKS = builder.comment("Maximum number of hull blocks after docking.")
                .defineInRange("maxMergedHullBlocks", 64_000, 1, Integer.MAX_VALUE);
        MAX_MERGED_LENGTH = builder.comment("Maximum side of the merged ship's bounding box in metres.")
                .defineInRange("maxMergedLength", 256, 1, Integer.MAX_VALUE);
        MAX_MERGED_STAGES = builder.comment("Maximum number of stages after docking.")
                .defineInRange("maxMergedStages", 144, ShipDesign.MAX_STAGES, ShipDesign.MAX_MERGED_STAGES);
        builder.pop();
        builder.push("orbitalPhysics");
        ORBIT_ENTRY_DISTANCE = builder.comment("Distance in metres for entering local physics or merging orbital regions.")
                .defineInRange("entryDistance", 1_000.0, 1.0, 4_000.0);
        ORBIT_EXIT_DISTANCE = builder.comment("Distance in metres for an isolated member to leave its orbital region.",
                        "The effective distance is at least one metre greater than entryDistance.")
                .defineInRange("exitDistance", 1_200.0, 2.0, 4_001.0);
        ORBIT_ENTRY_SPEED = builder.comment("Maximum relative speed in metres per second for entry or merging orbital regions.")
                .defineInRange("maxEntrySpeed", 40.0, 0.0, 1_000.0);
        BATCH_BUILD_MIN_HULL_BLOCKS = builder.comment("Minimum hull blocks for incremental construction during orbit entry, loading, docking or dimension changes.",
                        "0 always uses per-block construction.")
                .defineInRange("batchBuildMinHullBlocks", 3_000, 0, Integer.MAX_VALUE);
        BUILD_BUDGET_MILLIS = builder.comment("Milliseconds per server tick shared by incremental ship plot writes.")
                .defineInRange("buildBudgetMillis", 30.0, 1.0, 100.0);
        builder.pop();
        FACILITY = new FacilityConfig(builder);
        builder.comment("Saved when creating a world and reused to generate orbits for added celestial bodies.").push("star_system");
        STAR_SYSTEM_SPACING = builder.comment("The semi-major axis range selected for each orbiting body: near, medium, or far.")
                .define("orbit_spacing", "medium", value -> "near".equals(value) || "medium".equals(value) || "far".equals(value));
        STAR_SYSTEM_SHAPE = builder.comment("The generated orbit shape for each orbiting body: regular or natural.")
                .define("orbit_shape", "regular", value -> "regular".equals(value) || "natural".equals(value));
        STAR_SYSTEM_SEED = builder.comment("A signed 64-bit decimal seed. Leave blank to derive it from the world seed.")
                .define("seed", "", ShipServerConfig::validStarSystemSeed);
        builder.pop();
        builder.comment("Read-only orbit preview, applied at server startup.").push("webPreview");
        WEB_PREVIEW_ENABLED = builder.define("enabled", false);
        WEB_PREVIEW_ADDRESS = builder.comment("HTTP listening address.")
                .define("bindAddress", "127.0.0.1", value -> value instanceof String address && !address.isBlank());
        WEB_PREVIEW_PORT = builder.comment("HTTP listening port.").defineInRange("port", 8765, 1, 65535);
        WEB_PREVIEW_VISIBILITY = builder.comment("Show PUBLIC ships only, or ALL ships.")
                .defineEnum("visibility", WebPreviewScope.PUBLIC);
        WEB_PREVIEW_MAX_CONNECTIONS = builder.comment("Maximum simultaneous browser event streams.")
                .defineInRange("maxConnections", 16, 1, 256);
        builder.pop();
        builder.push("surface_map");
        MOTHER_PLANET_SURFACE_MAP_WIDTH = builder.comment("Surface map width for the mother planet: 512, 1024 or 2048.",
                        "The height is half the width. Other bodies use 512 by 256.")
                .define("mother_planet_width", 1024, value -> value instanceof Integer width
                        && (width == 512 || width == 1024 || width == 2048));
        builder.pop();
        SPEC = builder.build();
    }

    private ShipServerConfig() {}

    public enum WebPreviewScope {
        PUBLIC, ALL
    }

    static ShipDocking.CaptureLimits dockingLimits() {
        return new ShipDocking.CaptureLimits(DOCK_DISTANCE.get(), DOCK_SPEED.get(), DOCK_ANGLE.get());
    }

    @Nullable
    static ShipDocking.CaptureLimits softCaptureLimits(ShipDocking.CaptureLimits dockingLimits) {
        return dockingLimits.softCapture(SOFT_CAPTURE_DISTANCE.get(), SOFT_CAPTURE_SPEED.get(), SOFT_CAPTURE_ANGLE.get());
    }

    public static long debrisLifetimeTicks() {
        return LIFETIME.get() * 20L;
    }

    public static double orbitEntryDistance() {
        return ORBIT_ENTRY_DISTANCE.get();
    }

    public static double orbitExitDistance() {
        return Math.max(orbitEntryDistance() + 1, ORBIT_EXIT_DISTANCE.get());
    }

    public static double orbitEntrySpeed() {
        return ORBIT_ENTRY_SPEED.get();
    }

    private static boolean launchPolicy(Object value) {
        return "full".equals(value) || "supply".equals(value);
    }

    public static double joulesPerFe() {
        return SPEC.isLoaded() ? JOULES_PER_FE.get() : 1;
    }

    public static boolean supplyPower() {
        return "supply".equals(LAUNCH_POWER.get());
    }

    public static boolean supplyFuel() {
        return "supply".equals(LAUNCH_FUEL.get());
    }

    public static int batchBuildMinHullBlocks() {
        return BATCH_BUILD_MIN_HULL_BLOCKS.get();
    }

    public static boolean incrementalBuild(ShipDesign design) {
        int threshold = batchBuildMinHullBlocks();
        return threshold > 0 && design.hullBlockCount() >= threshold;
    }

    public static String starSystemSpacing() {
        return STAR_SYSTEM_SPACING.get();
    }

    public static String starSystemShape() {
        return STAR_SYSTEM_SHAPE.get();
    }

    public static String starSystemSeed() {
        return STAR_SYSTEM_SEED.get().trim();
    }

    public static int motherPlanetSurfaceMapWidth() {
        return MOTHER_PLANET_SURFACE_MAP_WIDTH.get();
    }

    private static boolean validStarSystemSeed(Object value) {
        if (!(value instanceof String input)) {
            return false;
        }
        String seed = input.trim();
        if (seed.isEmpty()) {
            return true;
        }
        try {
            Long.parseLong(seed);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
