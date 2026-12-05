package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The actions assigned to each stage in design order. A two-piece fairing is a single action. */
public record ShipStageActions(List<List<Action>> stages, int firstIgnitionStage) {
    public static ShipStageActions calculate(ShipDesign design) {
        var stages = new ArrayList<List<Action>>(design.stageCount());
        for (int i = 0; i < design.stageCount(); i++) {
            stages.add(new ArrayList<>());
        }
        var fairingLinks = new BitSet(design.links().size());
        for (var fairing : HullFairings.groups(design)) {
            int link = fairing.links().getFirst();
            int stage = design.links().get(link).separationStage();
            stages.get(stage).add(new Action(Kind.FAIRING, link, fairing));
            fairing.links().forEach(fairingLinks::set);
        }
        for (int link = 0; link < design.links().size(); link++) {
            int stage = design.links().get(link).separationStage();
            if (stage >= 0 && !fairingLinks.get(link)) {
                stages.get(stage).add(new Action(Kind.SEPARATION, link, null));
            }
        }
        int firstIgnition = design.stageCount();
        for (int node = 0; node < design.nodes().size(); node++) {
            int stage = design.nodes().get(node).engineStage();
            if (stage >= 0) {
                firstIgnition = Math.min(firstIgnition, stage);
                stages.get(stage).add(new Action(Kind.IGNITION, node, null));
            }
        }
        for (int node = 0; node < design.nodes().size(); node++) {
            int stage = design.nodes().get(node).parachuteStage();
            if (stage >= 0) {
                stages.get(stage).add(new Action(Kind.PARACHUTE, node, null));
            }
        }
        return new ShipStageActions(stages.stream().map(List::copyOf).toList(), firstIgnition);
    }

    public enum Kind { FAIRING, SEPARATION, IGNITION, PARACHUTE }

    public record Action(Kind kind, int index, @Nullable HullFairings.Group fairing) {}
}
