package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/** Remaining kg and J in blueprint node order, shared by the flight entity and the orbital store. */
record ShipPropellantData(ListTag fuel, ListTag electric) {
    static final ShipPropellantData EMPTY = new ShipPropellantData(new ListTag(), new ListTag());

    static ShipPropellantData launch(ShipDesign design) {
        var fuel = ShipServerConfig.supplyFuel() ? encode(new double[design.nodes().size()]) : new ListTag();
        var electric = ShipServerConfig.supplyPower() ? encode(new double[design.nodes().size()]) : new ListTag();
        return new ShipPropellantData(fuel, electric);
    }

    ShipPropellantData normalized(ShipDesign design) {
        int count = design.nodes().size();
        double[] kg = new double[count];
        double[] joules = new double[count];
        for (int index = 0; index < count; index++) {
            var node = design.nodes().get(index);
            kg[index] = initialAmount(fuel, count, index, StagePerformance.fuelCapacity(node), false);
            joules[index] = initialAmount(electric, count, index, StagePerformance.electricCapacity(node), false);
        }
        return new ShipPropellantData(encode(kg), encode(joules));
    }

    static ShipPropellantData read(CompoundTag tag, @Nullable ShipDesign.SourceNodes source) {
        var fuel = tag.getList("Fuel", Tag.TAG_DOUBLE);
        var electric = tag.getList("Electric", Tag.TAG_DOUBLE);
        return source == null ? new ShipPropellantData(fuel, electric)
                : new ShipPropellantData(retain(fuel, source), retain(electric, source));
    }

    private static ListTag retain(ListTag amounts, ShipDesign.SourceNodes source) {
        var retained = new ListTag();
        if (amounts.size() == source.count()) {
            source.retained().forEach(index -> retained.add(amounts.get(index)));
        }
        return retained;
    }

    ShipPropellantData inSourceOrder(ShipDesign.SourceNodes source) {
        return new ShipPropellantData(expand(fuel, source), expand(electric, source));
    }

    private static ListTag expand(ListTag amounts, ShipDesign.SourceNodes source) {
        var expanded = new ListTag();
        for (int index : source.indices()) {
            expanded.add(index < 0 ? DoubleTag.valueOf(0) : amounts.get(index));
        }
        return expanded;
    }

    void write(CompoundTag tag) {
        tag.put("Fuel", fuel);
        tag.put("Electric", electric);
    }

    static void writeElectric(CompoundTag tag, @Nullable ShipDesign.SourceNodes source, double[] amounts) {
        var electric = encode(amounts);
        tag.put("Electric", source == null ? electric : expand(electric, source));
    }

    static ListTag encode(double[] amounts) {
        var tag = new ListTag();
        for (double amount : amounts) {
            tag.add(DoubleTag.valueOf(amount));
        }
        return tag;
    }

    static double initialAmount(ListTag saved, int count, int index, double capacity, boolean damaged) {
        double remaining = saved.size() == count ? saved.getDouble(index) : capacity;
        return !damaged && Double.isFinite(remaining) ? Math.clamp(remaining, 0, capacity) : 0;
    }
}
