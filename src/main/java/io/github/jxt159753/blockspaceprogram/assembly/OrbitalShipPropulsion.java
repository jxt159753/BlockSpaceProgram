package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;

/** Reads and writes the same per-part propellant saved by the local flight entity. */
public final class OrbitalShipPropulsion {
    private final CompoundTag shipData;
    @Nullable
    private final ShipDesign.SourceNodes sourceNodes;
    private final double[] partFuel;
    private final double[] partElectric;
    private final double[] electricCapacity;
    private final int[] groups;
    private final VacuumPropulsion propulsion;
    private final int stage;
    private final ShipFlightControl.LandingLegStatus landingLegs;
    private final ShipDesign design;
    private final BitSet damage;
    private final BitSet deployedPanels;
    private final BitSet brokenPanels;
    private final boolean hasSolarPower;
    private @Nullable ShipSolarPanels solarPanels;

    private OrbitalShipPropulsion(CompoundTag shipData, ShipDesign design, int stage, ShipPropellantData saved, BitSet damage) {
        this.shipData = shipData;
        this.design = design;
        this.damage = damage;
        sourceNodes = design.sourceNodes();
        this.stage = stage;
        landingLegs = ShipLandingLegs.savedStatus(design, AssembledShipEntity.readRetractedLandingLegs(shipData, sourceNodes), damage);
        deployedPanels = AssembledShipEntity.readDeployedSolarPanels(shipData, sourceNodes);
        brokenPanels = AssembledShipEntity.readBrokenSolarPanels(shipData, design);
        boolean solar = false;
        int panel = 0;
        for (int node = 0; node < design.nodes().size(); node++) {
            for (var wing : design.nodes().get(node).solarPanels()) {
                solar |= wing.performance().power() > 0 && deployedPanels.get(node) && !damage.get(node) && !brokenPanels.get(panel);
                panel++;
            }
        }
        hasSolarPower = solar;
        int count = design.nodes().size();
        partFuel = new double[count];
        partElectric = new double[count];
        electricCapacity = new double[count];
        groups = StagePerformance.tankGroups(design);
        double[] groupFuel = new double[count];
        var engines = new VacuumPropulsion.Builder(count);
        boolean hasCommand = design.hasCommandNode();
        double dryMass = 0;
        double generation = 0;
        for (ShipDesign.Branch branch : design.tree(Set.of())) {
            int index = branch.node();
            var node = design.nodes().get(index);
            int group = groups[index];
            boolean damaged = damage.get(index);
            partFuel[index] = ShipPropellantData.initialAmount(saved.fuel(), count, index,
                    StagePerformance.fuelCapacity(node), damaged);
            electricCapacity[index] = damaged ? 0 : StagePerformance.electricCapacity(node);
            partElectric[index] = ShipPropellantData.initialAmount(saved.electric(), count, index, electricCapacity[index], damaged);
            groupFuel[group] += partFuel[index];
            dryMass += node.dryMass();
            if (!damaged) {
                generation += node.generatorPower();
                if (hasCommand && ShipFlightState.hasIgnited(node.engineStage(), stage)) {
                    StagePerformance.addVacuumEngines(engines, group, node);
                }
            }
        }
        propulsion = engines.build(ShipFlightState.flightDryMass(dryMass) + Arrays.stream(partFuel).sum(),
                groupFuel, Arrays.stream(partElectric).sum(), generation);
    }

    @Nullable
    public static ShipDesign readSavedLayout(HolderLookup.Provider registries, CompoundTag shipData) {
        if (!shipData.contains("Blueprint", Tag.TAG_COMPOUND)) {
            return null;
        }
        return AssembledShipEntity.design(ItemStack.parseOptional(registries, shipData.getCompound("Blueprint")));
    }

    public static boolean hasWorkingProbeCore(HolderLookup.Provider registries, CompoundTag shipData) {
        var design = readSavedLayout(registries, shipData);
        if (design == null) {
            return false;
        }
        var damage = AssembledShipEntity.readDamagedParts(shipData);
        var source = design.sourceNodes();
        return design.hasWorkingProbeCore(source == null ? damage : source.remap(damage));
    }

    @Nullable
    public static OrbitalShipPropulsion read(HolderLookup.Provider registries, CompoundTag shipData) {
        ShipDesign design = readSavedLayout(registries, shipData);
        if (design == null) {
            return null;
        }
        int stage = shipData.contains("FlightStage") ? Math.min(shipData.getInt("FlightStage"), design.stageCount() - 1) : -2;
        if (stage < -1) {
            stage = ShipFlightState.initialStage(design);
        }
        var source = design.sourceNodes();
        var damage = AssembledShipEntity.readDamagedParts(shipData);
        return new OrbitalShipPropulsion(shipData, design, stage, ShipPropellantData.read(shipData, source),
                source == null ? damage : source.remap(damage));
    }

    public VacuumPropulsion propulsion() {
        return propulsion;
    }

    /** Estimates live propulsion from a fuel reading or, if unavailable, the synced total. */
    @Nullable
    public static VacuumPropulsion estimateLive(AssembledShipEntity ship, @Nullable FuelTransfer.Reading reading) {
        var design = ship.design();
        if (design == null) {
            return null;
        }
        var groups = StagePerformance.tankGroups(design);
        var damage = ship.damagedParts();
        int stage = ship.activeStage();
        var engineGroups = new VacuumPropulsion.Builder(groups.length);
        double[] groupFuel = new double[groups.length];
        double dryMass = 0;
        double capacity = 0;
        double generation = 0;
        for (int index = 0; index < groups.length; index++) {
            var node = design.nodes().get(index);
            dryMass += node.dryMass();
            if (!damage.get(index)) {
                generation += node.generatorPower();
                double tank = StagePerformance.fuelCapacity(node);
                groupFuel[groups[index]] += tank;
                capacity += tank;
                if (ShipFlightState.hasIgnited(node.engineStage(), stage)) {
                    StagePerformance.addVacuumEngines(engineGroups, groups[index], node);
                }
            }
        }
        if (!readFuelGroups(groupFuel, reading)) {
            double fill = capacity > 0 ? Math.clamp(ship.fuel() / capacity, 0, 1) : 0;
            for (int group = 0; group < groupFuel.length; group++) {
                groupFuel[group] *= fill;
            }
        }
        return engineGroups.build(ShipFlightState.flightDryMass(dryMass) + Arrays.stream(groupFuel).sum(),
                groupFuel, ship.electric(), generation);
    }

    private static boolean readFuelGroups(double[] fuel, @Nullable FuelTransfer.Reading reading) {
        if (reading == null) {
            return false;
        }
        // A staging or damage update can arrive before the fuel snapshot for the new layout.
        for (var segment : reading.segments()) {
            int group = segment.id() - 1;
            if (group < 0 || group >= fuel.length || Math.abs(fuel[group] - segment.capacity()) > 1e-6) {
                return false;
            }
        }
        for (var segment : reading.segments()) {
            fuel[segment.id() - 1] = segment.fuel();
        }
        return true;
    }

    public int stage() {
        return stage;
    }

    public ShipFlightControl.LandingLegStatus landingLegs() {
        return landingLegs;
    }

    public SolarPanelDeployment.Status solarPanelsStatus() {
        int panel = 0;
        for (int node = 0; node < design.nodes().size(); node++) {
            int count = design.nodes().get(node).solarPanels().size();
            if (deployedPanels.get(node) && !damage.get(node) && brokenPanels.nextClearBit(panel) < panel + count) {
                return SolarPanelDeployment.Status.DEPLOYED;
            }
            panel += count;
        }
        return SolarPanelDeployment.Status.RETRACTED;
    }

    public int brokenSolarPanels() {
        return brokenPanels.cardinality();
    }

    public boolean hasSolarPower() {
        return hasSolarPower;
    }

    public double solarPower(@Nullable Vec3 sun, Quaterniondc orientation) {
        if (!hasSolarPower || sun == null) {
            return 0;
        }
        if (solarPanels == null) {
            solarPanels = new ShipSolarPanels(design, ShipSolarPanel.collisionCells(design));
            solarPanels.restore(deployedPanels, brokenPanels);
        }
        return solarPanels.power(sun, orientation, damage);
    }

    public ShipFlightControl.Power power(double demand, double solarPower) {
        return new ShipFlightControl.Power(Arrays.stream(partElectric).sum(), Arrays.stream(electricCapacity).sum(),
                propulsion.generation() + solarPower, demand);
    }

    public VacuumPropulsion.BurnSimulation startBurn(double solarPower) {
        return propulsion.startBurn(Arrays.stream(electricCapacity).sum(), propulsion.generation() + solarPower,
                change -> ElectricalPower.balance(partElectric, electricCapacity, change));
    }

    public boolean canCharge() {
        if (propulsion.generation() > 0 || hasSolarPower) {
            for (int index = 0; index < partElectric.length; index++) {
                if (partElectric[index] < electricCapacity[index]) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Update only the charge in the most recent snapshot, which may have acquired new metadata. */
    public void charge(CompoundTag updated, double seconds, double solarPower) {
        ElectricalPower.balance(partElectric, electricCapacity, (propulsion.generation() + solarPower) * seconds);
        ShipPropellantData.writeElectric(updated, sourceNodes, partElectric);
    }

    public CompoundTag afterBurn(VacuumPropulsion.Burn burn) {
        var fuel = new ListTag();
        for (int i = 0; i < partFuel.length; i++) {
            fuel.add(DoubleTag.valueOf(partFuel[i] * burn.fuelFraction(groups[i])));
        }
        var updated = shipData.copy();
        var propellant = new ShipPropellantData(fuel, ShipPropellantData.encode(partElectric));
        (sourceNodes == null ? propellant : propellant.inSourceOrder(sourceNodes)).write(updated);
        return updated;
    }
}
