package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Vacuum estimates with no fuel flow across a separable link. */
public record StagePerformance(double deltaV, double burnTime, Vector3dc thrust, double wetMass,
        double fullMass, double parachuteArea) {
    public static List<StagePerformance> calculate(ShipDesign design) {
        int count = design.nodes().size();
        double[] fuel = new double[count];
        double[] electric = new double[count];
        for (int i = 0; i < count; i++) {
            var node = design.nodes().get(i);
            fuel[i] = fuelCapacity(node);
            electric[i] = electricCapacity(node);
        }
        return simulate(design, -1, tankGroups(design), fuel.clone(), fuel, electric,
                new BitSet(), new BitSet(), ShipEngineSettings.EMPTY);
    }

    /**
     * Estimates stages starting at max(0, currentStage). The graph is already cut through the current stage.
     * Synced ignition bits include progress carried over from docked ships. An empty result means the
     * segment snapshot no longer matches the graph or damage state.
     */
    public static List<StagePerformance> calculateRemaining(ShipDesign design, int currentStage,
            List<FuelTransfer.Segment> segments, double charge, BitSet damaged, BitSet ignited,
            ShipEngineSettings settings) {
        int count = design.nodes().size();
        int[] groups = tankGroups(design);
        double[] fullTanks = new double[count];
        double[] groupCapacity = new double[count];
        double[] electric = new double[count];
        for (int i = damaged.nextClearBit(0); i < count; i = damaged.nextClearBit(i + 1)) {
            var node = design.nodes().get(i);
            fullTanks[i] = fuelCapacity(node);
            groupCapacity[groups[i]] += fullTanks[i];
            electric[i] = electricCapacity(node);
        }

        double[] fills = new double[count];
        var members = new BitSet(count);
        var seenGroups = new BitSet(count);
        for (var segment : segments) {
            int group = segment.id() - 1;
            if (group < 0 || group >= count || groups[group] != group || seenGroups.get(group)
                    || segment.nodes().isEmpty() || !Double.isFinite(segment.capacity()) || !Double.isFinite(segment.fuel())
                    || Math.abs(segment.capacity() - groupCapacity[group]) > 1e-6
                    || segment.fuel() < 0 || segment.fuel() > segment.capacity() + 1e-6) {
                return List.of();
            }
            seenGroups.set(group);
            for (int node : segment.nodes()) {
                if (node < 0 || node >= count || groups[node] != group || members.get(node)) {
                    return List.of();
                }
                members.set(node);
            }
            fills[group] = groupCapacity[group] == 0 ? 0 : Math.min(1, segment.fuel() / groupCapacity[group]);
        }
        if (members.cardinality() != count) {
            return List.of();
        }

        double[] fuel = new double[count];
        double electricCapacity = Arrays.stream(electric).sum();
        // Only total charge is synced. Allocate it by capacity for future splits.
        double electricFill = electricCapacity == 0 ? 0 : Math.clamp(charge / electricCapacity, 0, 1);
        for (int i = 0; i < count; i++) {
            fuel[i] = fullTanks[i] * fills[groups[i]];
            electric[i] *= electricFill;
        }
        return simulate(design, currentStage, groups, fullTanks, fuel, electric, damaged, ignited, settings);
    }

    private static List<StagePerformance> simulate(ShipDesign design, int currentStage, int[] group, double[] fullTanks,
            double[] fuel, double[] electric, BitSet damaged, BitSet ignited, ShipEngineSettings settings) {
        int count = design.nodes().size();
        Set<Integer> detached = new HashSet<>();
        int start = Math.max(0, currentStage);
        List<StagePerformance> performance = new ArrayList<>();
        var attached = design.tree(detached);
        if (currentStage < 0) {
            attached = afterSeparation(design, detached, attached, start);
        }
        for (int stage = start; stage < design.stageCount(); stage++) {
            double[] groupFuel = new double[count];
            var engines = new VacuumPropulsion.Builder(count);
            double wetMass = 0;
            double fullMass = 0;
            double parachuteArea = 0;
            double charge = 0;
            for (ShipDesign.Branch branch : attached) {
                int index = branch.node();
                var node = design.nodes().get(index);
                int tankGroup = group[index];
                groupFuel[tankGroup] += fuel[index];
                wetMass += node.dryMass() + fuel[index];
                fullMass += node.dryMass() + fullTanks[index];
                if (!damaged.get(index)) {
                    for (var parachute : node.parachutes()) {
                        parachuteArea += parachute.performance().dragArea();
                    }
                }
                charge += electric[index];
                boolean hasIgnited = ignited.get(index)
                        || ShipEngineIgnition.hasIgnited(index, node.engineStage(), stage, ShipDockingState.EMPTY);
                addControlledVacuumEngines(engines, tankGroup, node, index, hasIgnited, damaged.get(index), settings);
            }

            var next = afterSeparation(design, detached, attached, stage + 1);
            boolean[] retained = new boolean[count];
            for (var branch : next) {
                retained[branch.node()] = true;
            }
            boolean[] separatingGroups = new boolean[count];
            boolean drainedBeforeSeparation = false;
            for (var branch : attached) {
                int i = branch.node();
                int tankGroup = group[i];
                if (!retained[i]) {
                    separatingGroups[tankGroup] = true;
                    // An already-drained booster leaves the core's remaining burn to the next stage.
                    drainedBeforeSeparation |= stage == currentStage && fullTanks[i] > 0
                            && groupFuel[tankGroup] == 0 && engines.hasEngine(tankGroup);
                }
            }
            var propulsion = engines.build(wetMass, groupFuel, charge);
            var burn = propulsion.burnStage(separatingGroups, drainedBeforeSeparation);
            performance.add(new StagePerformance(burn.deltaV(), burn.seconds(), propulsion.thrustVector(),
                    wetMass, fullMass, parachuteArea));
            double electricFraction = burn.electricFraction(charge);
            for (var branch : next) {
                int i = branch.node();
                fuel[i] *= burn.fuelFraction(group[i]);
                electric[i] *= electricFraction;
            }
            attached = next;
        }
        return List.copyOf(performance);
    }

    public double thrustToWeight() {
        return thrustToWeight(VacuumPropulsion.STANDARD_GRAVITY);
    }

    public double thrustToWeight(double gravity) {
        return wetMass > 0 ? thrust.length() / (wetMass * gravity) : 0;
    }

    private static List<ShipDesign.Branch> afterSeparation(ShipDesign design, Set<Integer> detached,
            List<ShipDesign.Branch> attached, int stage) {
        boolean cut = false;
        for (int i = 0; i < design.links().size(); i++) {
            if (design.links().get(i).separationStage() == stage) {
                cut |= detached.add(i);
            }
        }
        return cut ? design.tree(detached) : attached;
    }

    static int[] separationStages(ShipDesign design, int[] groups) {
        int[] stages = new int[groups.length];
        Arrays.fill(stages, -1);
        for (var branch : design.tree(Set.of())) {
            int group = groups[branch.node()];
            if (branch.parent() >= 0 && group != 0 && group != groups[branch.parent()]) {
                int stage = design.links().get(branch.link()).separationStage();
                if (stage >= 0 && (stages[group] < 0 || stage < stages[group])) {
                    stages[group] = stage;
                }
            }
        }
        return stages;
    }

    static int[] tankGroups(ShipDesign design) {
        var separators = new HashSet<Integer>();
        for (int i = 0; i < design.links().size(); i++) {
            if (design.links().get(i).separable()) {
                separators.add(i);
            }
        }
        int[] groups = new int[design.nodes().size()];
        for (var group : design.components(separators)) {
            for (int node : group) {
                groups[node] = group.getFirst();
            }
        }
        return groups;
    }

    static double fuelFlow(double thrust, double isp) {
        return thrust / (VacuumPropulsion.STANDARD_GRAVITY * isp);
    }

    static void addVacuumEngines(VacuumPropulsion.Builder engines, int group, ShipDesign.Node node) {
        addControlledVacuumEngines(engines, group, node, 0, true, false, ShipEngineSettings.EMPTY);
    }

    static void addControlledVacuumEngines(VacuumPropulsion.Builder engines, int group, ShipDesign.Node node,
            int index, boolean ignited, boolean damaged, ShipEngineSettings settings) {
        addControlledVacuumEngines(engines, group, node, index, ignited, damaged, settings, null);
    }

    static void addControlledVacuumEngines(VacuumPropulsion.Builder engines, int group, ShipDesign.Node node,
            int index, boolean ignited, boolean damaged, ShipEngineSettings settings, @Nullable Quaterniondc segment) {
        if (!ignited || damaged) {
            return;
        }
        var specs = node.engines();
        for (int i = 0; i < specs.size(); i++) {
            var setting = settings.get(index, i);
            // The vacuum simulation tracks fuel and electricity depletion across the burn.
            if (setting.opening() > 0) {
                addVacuumEngine(engines, group, node, specs.get(i), setting.opening(), segment);
            }
        }
    }

    private static void addVacuumEngine(VacuumPropulsion.Builder engines, int group, ShipDesign.Node node,
            PartEngine engine, double opening, @Nullable Quaterniondc segment) {
        var direction = node.thrustDirection(engine);
        var rating = engine.performance();
        double force = rating.thrust() * opening;
        var thrust = new Vector3d(direction.x, direction.y, direction.z).mul(force);
        if (segment != null) segment.transform(thrust);
        engines.addEngine(group, thrust, fuelFlow(force, rating.vacuumSpecificImpulse()), engine.electricPower() * opening);
    }

    static double fuelCapacity(ShipDesign.Node node) {
        var properties = node.properties();
        return properties == null ? 0 : properties.fuelCapacity().values().stream().mapToDouble(Double::doubleValue).sum();
    }

    static double electricCapacity(ShipDesign.Node node) {
        var properties = node.properties();
        return properties == null ? 0 : properties.electricCapacity();
    }
}
