package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class ManeuverPlanTest {
    @Test
    public void cancelledNodeStaysCancelledAcrossGuidanceUpdatesAndToggles() {
        var node = burn(60, 20);
        var plan = planWith(node);
        plan.toggleAutomatic(node);
        assertEquals(Phase.WAITING, plan.phase(node));
        assertTrue(plan.canIgniteAutomatically(node));

        plan.recordPhase(node, Phase.CANCELLED);
        plan.recordPhase(node, Phase.NONE);
        plan.recordPhase(node, Phase.WAITING);
        plan.toggleAutomatic(node);
        assertEquals(Phase.CANCELLED, plan.phase(node));
        assertFalse(plan.canToggleAutomatic(node));
        assertFalse(plan.canIgniteAutomatically(node));
    }

    @Test
    public void anAttemptKeepsItsActualPhaseAndCanFinishManually() {
        var node = burn(60, 20);
        var plan = planWith(node);
        plan.toggleAutomatic(node);
        plan.recordPhase(node, Phase.BURNING);
        assertEquals(Phase.BURNING, plan.phase(node));
        assertFalse(plan.canIgniteAutomatically(node));
        assertFalse(plan.canToggleAutomatic(node));

        plan.recordPhase(node, Phase.ALIGNING);
        assertEquals(Phase.ALIGNING, plan.displayPhase(node, 61));
        plan.recordPhase(node, Phase.CANCELLED);
        plan.recordPhase(node, Phase.TAPERING);
        assertEquals(Phase.TAPERING, plan.phase(node));
        assertFalse(plan.canIgniteAutomatically(node));
        plan.recordPhase(node, Phase.COMPLETE);
        plan.recordPhase(node, Phase.NONE);
        assertEquals(Phase.COMPLETE, plan.phase(node));
        assertTrue(plan.pendingBurns().isEmpty());
        assertNull(plan.nextBurn(50));
    }

    @Test
    public void movingAndEditingACancelledNodeKeepTheOutcome() {
        var original = burn(60, 20);
        var moved = burn(64, 20);
        var edited = burn(64, 25);
        var plan = planWith(original);
        plan.toggleAutomatic(original);
        plan.recordPhase(original, Phase.CANCELLED);

        plan.setBurns(List.of(moved), original, moved);
        plan.recordPhase(moved, Phase.NONE);
        plan.setBurns(List.of(edited), moved, edited);
        assertEquals(Phase.CANCELLED, plan.displayPhase(edited, 65));
        assertFalse(plan.canToggleAutomatic(edited));
        assertFalse(plan.canIgniteAutomatically(edited));
        assertEquals(edited, plan.nextBurn(54));
    }

    @Test
    public void replacingWaitingNodeKeepsItsSettingAndReplacingBurningNodeKeepsItsAttempt() {
        var original = burn(60, 20);
        var moved = burn(64, 20);
        var movedAgain = burn(68, 20);
        var plan = planWith(original);
        plan.toggleAutomatic(original);
        plan.recordPhase(original, Phase.ALIGNING);
        plan.setBurns(List.of(moved), original, moved);
        assertEquals(Phase.WAITING, plan.phase(moved));
        assertTrue(plan.canIgniteAutomatically(moved));

        plan.recordPhase(moved, Phase.BURNING);
        plan.setBurns(List.of(movedAgain), moved, movedAgain);
        assertEquals(Phase.NONE, plan.phase(movedAgain));
        assertFalse(plan.canIgniteAutomatically(movedAgain));
    }

    @Test
    public void deletingAndRecreatingTheSameBurnStartsWithAFreshSetting() {
        var node = burn(60, 20);
        var plan = planWith(node);
        plan.toggleAutomatic(node);
        plan.recordPhase(node, Phase.CANCELLED);
        plan.setBurns(List.of(), node, null);
        plan.recordPhase(node, Phase.CANCELLED);

        var recreated = burn(60, 20);
        plan.setBurns(List.of(recreated), null, recreated);
        assertEquals(Phase.NONE, plan.phase(recreated));
        assertFalse(plan.canIgniteAutomatically(recreated));
        assertTrue(plan.canToggleAutomatic(recreated));
        plan.toggleAutomatic(recreated);
        assertTrue(plan.canIgniteAutomatically(recreated));
    }

    @Test
    public void endedNodesDoNotBlockTheNextNode() {
        var first = burn(60, 20);
        var second = burn(80, 30);
        var third = burn(100, 40);
        var next = burn(120, 50);
        var plan = planWith(first, second, third, next);
        for (var node : plan.burns()) {
            plan.toggleAutomatic(node);
        }
        plan.recordPhase(first, Phase.CANCELLED);
        plan.recordPhase(second, Phase.MISSED);
        plan.recordPhase(third, Phase.INTERRUPTED);
        plan.recordPhase(third, Phase.NONE);

        assertEquals(Phase.CANCELLED, plan.phase(first));
        assertEquals(Phase.MISSED, plan.phase(second));
        assertEquals(Phase.INTERRUPTED, plan.phase(third));
        assertEquals(next, plan.nextBurn(50));
        assertTrue(plan.canIgniteAutomatically(next));
        assertEquals(Phase.MISSED, plan.displayPhase(next, 125));
    }

    private static ManeuverPlan planWith(Burn... nodes) {
        var plan = new ManeuverPlan();
        plan.setBurns(List.of(nodes), null, null);
        return plan;
    }

    private static Burn burn(double seconds, double deltaV) {
        return new Burn(seconds, new OrbitVector(deltaV, 0, 0));
    }
}
