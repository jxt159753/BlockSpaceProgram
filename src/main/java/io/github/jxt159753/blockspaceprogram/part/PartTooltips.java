package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.state.BlockState;

public final class PartTooltips {
    private static final String PREFIX = "tooltip.blockspaceprogram.";
    private static final double PARACHUTE_REFERENCE_MASS = 1_000;
    private static final double OVERWORLD_SEA_LEVEL_GRAVITY = 9.8;
    private static final double OVERWORLD_SEA_LEVEL_DENSITY = 1.225;
    private static BooleanSupplier detailsKey = () -> false;

    private PartTooltips() {}

    public static void setDetailsKey(BooleanSupplier key) {
        detailsKey = key;
    }

    public static boolean detailsRequested() {
        return detailsKey.getAsBoolean();
    }

    public static boolean appendDescription(List<Component> tooltip, String path, int usageLines) {
        tooltip.add(text(path));
        if (!detailsRequested()) {
            if (usageLines > 0) {
                tooltip.add(detailsHint());
            }
            return false;
        }
        for (int line = 1; line <= usageLines; line++) {
            String key = path + ".usage." + line;
            String binding = switch (key) {
                case "solar_panel.usage.2" -> "key.blockspaceprogram.toggle_solar_panels";
                case "landing_leg.usage.3", "heavy_landing_leg.usage.3" -> "key.blockspaceprogram.toggle_landing_legs";
                default -> null;
            };
            tooltip.add(binding == null ? text(key)
                    : Component.translatable(PREFIX + key, Component.keybind(binding)).withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    public static Component detailsHint() {
        return Component.translatable(PREFIX + "hold_shift").withStyle(ChatFormatting.DARK_GRAY);
    }

    public static MutableComponent text(String key) {
        return Component.translatable(PREFIX + key).withStyle(ChatFormatting.GRAY);
    }

    public static void appendBlockStats(BlockState state, List<Component> tooltip) {
        // Marker values describe the invisible block. The fitted shell owns the flight properties.
        if (ShellMarkerBlock.isMarker(state)) {
            return;
        }
        var properties = BlockPartProperties.get(state);
        var defaults = BlockPartProperties.DEFAULT;
        addStat(tooltip, "mass", properties.mass(), defaults.mass(), "kg");
        double fuelCapacity = properties.fuelCapacity().values().stream().mapToDouble(Double::doubleValue).sum();
        addStat(tooltip, "fuel_capacity", fuelCapacity, 0, "kg");
        addStat(tooltip, "electric_capacity", TooltipNumbers.toKilo(properties.electricCapacity()), 0, "kJ");

        var chamber = ModularEngines.profile(state);
        var rcs = PartRcsThruster.lookup(state);
        double power = chamber == null ? properties.electricPower() : chamber.electricPower();
        addStat(tooltip, "electric_power", TooltipNumbers.toKilo(power), 0, "kW");
        addStat(tooltip, "heat_resistance", properties.heatResistance(), defaults.heatResistance(), "K");
        addStat(tooltip, "impact_resistance", properties.impactResistance(), defaults.impactResistance(), "m/s");
        addStat(tooltip, "drag_coefficient", properties.dragCoefficient(), defaults.dragCoefficient(), "");
        addStat(tooltip, "wheel_torque", properties.wheelTorque(), defaults.wheelTorque(), "N·m");
        addStat(tooltip, "generator_power", properties.generatorPower(), 0, "W");
        addStat(tooltip, "wheel_power", properties.wheelPower(), 0, "W");

        if (chamber != null) {
            addStat(tooltip, "thrust", TooltipNumbers.toKilo(chamber.thrust()), 0, "kN");
            tooltip.add(gimbal(chamber.gimbalDegrees()));
            for (var tier : chamber.tiers()) {
                tooltip.add(stat("specific_impulse_tier", number(tier.segments(), ""),
                        number(tier.vacuum(), "s"), number(tier.seaLevel(), "s")));
            }
        } else {
            addStat(tooltip, "thrust", TooltipNumbers.toKilo(properties.thrust()), 0, "kN");
            addStat(tooltip, "vacuum_specific_impulse", properties.vacuumSpecificImpulse(), 0, "s");
            addStat(tooltip, "sea_level_specific_impulse", properties.seaLevelSpecificImpulse(), 0, "s");
        }
        if (rcs != null) {
            addStat(tooltip, "rcs_thrust", rcs.thrust(), 0, "N");
            addStat(tooltip, "rcs_power", TooltipNumbers.toKilo(rcs.electricPower()), 0, "kW");
        }
        var parachute = PartParachute.lookup(state);
        if (parachute != null) {
            addStat(tooltip, "parachute_drag_area", parachute.dragArea(), 0, "m²");
            double speed = ParachutePerformance.terminalSpeed(PARACHUTE_REFERENCE_MASS, OVERWORLD_SEA_LEVEL_GRAVITY,
                    OVERWORLD_SEA_LEVEL_DENSITY, parachute.dragArea());
            tooltip.add(stat("parachute_descent_speed", number(speed, "m/s"), number(PARACHUTE_REFERENCE_MASS, "kg")));
        }
        var fin = PartGridFin.lookup(state);
        if (fin != null) {
            tooltip.add(stat("grid_fin_area", number(fin.area(), "m²")));
            tooltip.add(stat("grid_fin_time", number(fin.deploySeconds(), "s")));
        }
        var leg = PartLandingLeg.lookup(state);
        if (leg != null) {
            tooltip.add(stat("landing_leg_travel", number(leg.travel(), "m")));
            tooltip.add(stat("landing_leg_touchdown_speed", number(leg.maxTouchdownSpeed(), "m/s")));
            tooltip.add(stat("landing_leg_side", number(leg.reach(), "m"), number(leg.splay(), "°")));
            tooltip.add(stat("landing_leg_time", number(leg.deployTime(), "s")));
        }
        var solar = PartSolarPanel.lookup(state);
        if (solar != null) {
            tooltip.add(stat("solar_panel_power", number(solar.power(), "W")));
            tooltip.add(stat("solar_panel_length", number(solar.length(), "m")));
            tooltip.add(stat("solar_panel_pressure", number(solar.maxDynamicPressure(), "Pa")));
        }
    }

    public static Component gimbal(double degrees) {
        return stat("gimbal", number(degrees, "°"));
    }

    public static Component wheelTorque(double value) {
        return stat("wheel_torque", number(value, "N·m"));
    }

    public static Component generatorPower(double value) {
        return stat("generator_power", number(value, "W"));
    }

    public static Component wheelPower(double value) {
        return stat("wheel_power", number(value, "W"));
    }

    private static void addStat(List<Component> tooltip, String key, double value, double defaultValue, String unit) {
        if (value != defaultValue) {
            tooltip.add(stat(key, number(value, unit)));
        }
    }

    private static Component stat(String key, Component... values) {
        return Component.translatable(PREFIX + "stat." + key, (Object[]) values).withStyle(ChatFormatting.GRAY);
    }

    private static Component number(double value, String unit) {
        String formatted = TooltipNumbers.format(value);
        return Component.literal(unit.isEmpty() ? formatted : formatted + " " + unit).withStyle(ChatFormatting.WHITE);
    }
}
