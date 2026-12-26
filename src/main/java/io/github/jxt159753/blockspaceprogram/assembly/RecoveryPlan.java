package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** One plan per fuel segment, carried by a command node even when the segment is detached. */
public record RecoveryPlan(Target target, int reserveKg) {
    public static final RecoveryPlan NONE = new RecoveryPlan(Target.NONE, 0);
    static final Codec<RecoveryPlan> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Target::values).fieldOf("target").forGetter(RecoveryPlan::target),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("reserve_kg").forGetter(RecoveryPlan::reserveKg)
    ).apply(instance, RecoveryPlan::new));

    public enum Target implements StringRepresentable {
        NONE, HOME, DOWNRANGE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public boolean enabled() {
        return target != Target.NONE;
    }

    /** A tank can be removed without removing the control block. Keep undo and the saved blueprint in sync. */
    static ShipDesign fit(ShipDesign design) {
        if (design.nodes().stream().noneMatch(node -> node.recovery().enabled())) return design;
        for (var section : sections(design)) {
            var plan = design.nodes().get(section.command()).recovery();
            int reserve = Math.min(plan.reserveKg(), section.capacity());
            for (int index : section.members()) {
                if (reserve != plan.reserveKg() || index != section.command() && design.nodes().get(index).recovery().enabled()) {
                    design = section.apply(design, new RecoveryPlan(plan.target(), reserve));
                    break;
                }
            }
        }
        return design;
    }

    public static List<Section> sections(ShipDesign design) {
        int[] groups = StagePerformance.tankGroups(design);
        int[] separation = StagePerformance.separationStages(design, groups);
        var result = new ArrayList<Section>();
        for (int group = 1; group < groups.length; group++) {
            if (separation[group] < 0) continue;
            int command = -1;
            var members = new ArrayList<Integer>();
            double capacity = 0;
            for (int index = group; index < groups.length; index++) {
                if (groups[index] != group) continue;
                var node = design.nodes().get(index);
                members.add(index);
                capacity += StagePerformance.fuelCapacity(node);
                // Merging two segments can bring two plans together. Prefer the first planned command.
                if (node.isCommandNode() && (command < 0 || node.recovery().enabled()
                        && !design.nodes().get(command).recovery().enabled())) command = index;
            }
            if (command >= 0) {
                result.add(new Section(command, separation[group], List.copyOf(members), (int) capacity));
            }
        }
        return List.copyOf(result);
    }

    public record Section(int command, int stage, List<Integer> members, int capacity) {
        public double deltaV(ShipDesign design, int reserve) {
            var engines = new VacuumPropulsion.Builder(1);
            double dry = 0;
            double charge = 0;
            for (int index : members) {
                var node = design.nodes().get(index);
                dry += node.dryMass();
                charge += StagePerformance.electricCapacity(node);
                if (node.engineStage() >= 0 && node.engineStage() <= stage) {
                    StagePerformance.addVacuumEngines(engines, 0, node);
                }
            }
            double fuel = Math.clamp(reserve, 0, capacity);
            return fuel == 0 ? 0 : engines.build(dry + fuel, new double[]{fuel}, charge)
                    .burnStage(new boolean[1]).deltaV();
        }

        public ShipDesign apply(ShipDesign design, RecoveryPlan plan) {
            if (plan.reserveKg < 0 || plan.reserveKg > capacity) return design;
            var nodes = new ArrayList<>(design.nodes());
            for (int index : members) {
                var node = nodes.get(index);
                if (index == command || node.recovery().enabled()) {
                    nodes.set(index, node.withRecovery(index == command && plan.enabled() ? plan : NONE));
                }
            }
            return new ShipDesign(nodes, design.links(), design.stageCount());
        }
    }
}
