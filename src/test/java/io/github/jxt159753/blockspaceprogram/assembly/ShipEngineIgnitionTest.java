package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShipEngineIgnitionTest {
    @Test
    public void undockedIgnitionFollowsTheCurrentStage() {
        for (int currentStage = -1; currentStage < 4; currentStage++) {
            for (int engineStage = -1; engineStage < 4; engineStage++) {
                assertEquals(engineStage >= 0 && engineStage <= currentStage,
                        ShipEngineIgnition.hasIgnited(0, engineStage, currentStage, ShipDockingState.EMPTY));
            }
        }
    }

    @Test
    public void dockingRetainsTheIncomingShipsIgnitionProgress() {
        assertIncomingIgnition(dockedState(), 2);
    }

    @Test
    public void advancingThePrimaryStageKeepsTheIncomingIgnitionProgress() {
        var docking = dockedState();
        int next = docking.nextStage(2);
        assertEquals(3, next);
        assertIncomingIgnition(docking, next);
    }

    private static ShipDockingState dockedState() {
        // Place the incoming ship past the first 64 nodes of the merged layout.
        return stageBlock(65, 4, 2).merge(stageBlock(3, 3, 1), 65);
    }

    private static ShipDockingState stageBlock(int nodes, int stages, int progress) {
        var parts = new BitSet(nodes);
        parts.set(0, nodes);
        var block = new ShipDockingState.StageBlock(parts, 0, stages, progress, Optional.empty());
        return new ShipDockingState(List.of(block), Set.of());
    }

    private static void assertIncomingIgnition(ShipDockingState docking, int stage) {
        assertTrue(ShipEngineIgnition.hasIgnited(65, 4, stage, docking));
        assertTrue(ShipEngineIgnition.hasIgnited(66, 5, stage, docking));
        assertFalse(ShipEngineIgnition.hasIgnited(67, 6, stage, docking));
    }
}
