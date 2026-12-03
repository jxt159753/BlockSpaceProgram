package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.BitSet;

/** Stage-based ignition in design node order, independent of throttle and propellant. */
final class ShipEngineIgnition {
    private ShipEngineIgnition() {}

    static boolean hasIgnited(int node, int engineStage, int currentStage, ShipDockingState docking) {
        return engineStage >= 0 && engineStage <= docking.actionStage(node, currentStage);
    }

    static BitSet ignitedNodes(ShipDesign design, int stage, ShipDockingState docking) {
        var ignited = new BitSet(design.nodes().size());
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (!node.engines().isEmpty() && hasIgnited(index, node.engineStage(), stage, docking)) {
                ignited.set(index);
            }
        }
        return ignited;
    }
}
