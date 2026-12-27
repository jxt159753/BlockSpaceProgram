package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ConfirmHull;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.NodeStages;
import io.github.jxt159753.blockspaceprogram.assembly.RecoveryPlan.Target;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture.*;
import static org.junit.Assert.*;

public class RecoveryPlanTest {
    private static final RecoveryPlan HOME = new RecoveryPlan(Target.HOME, 30);

    @BeforeClass
    public static void initialize() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
    }

    @AfterClass
    public static void unloadConfig() {
        ShipDockingTest.unloadConfig();
    }

    @Test
    public void onlyDetachedGroupsWithACommandQualifyAndDeltaVUsesTheWholeGroup() {
        assertTrue(RecoveryPlan.sections(rocket()).isEmpty());
        var design = recoverableRocket();
        var sections = RecoveryPlan.sections(design);
        assertEquals(List.of(new RecoveryPlan.Section(2, 1, List.of(1, 2), 60)), sections);
        var booster = sections.getFirst();
        assertEquals(0, booster.deltaV(design, 0), 0);
        assertEquals(1_000 * Math.log(230.0 / 200), booster.deltaV(design, 30), 1e-9);
        assertSame(design, booster.apply(design, new RecoveryPlan(Target.DOWNRANGE, 61)));
        var changed = booster.apply(design, HOME);
        assertEquals(RecoveryPlan.NONE, changed.nodes().get(1).recovery());
        assertEquals(HOME, changed.nodes().get(2).recovery());
        assertEquals(design, booster.apply(changed, RecoveryPlan.NONE));
        assertTrue(RecoveryPlan.sections(new ShipDesign(design.nodes(),
                List.of(link(0, 1, -1), link(1, 2, -1)), 2)).isEmpty());
    }

    @Test
    public void mergingPlannedSectionsKeepsOnlyTheFirstPlannedCommand() {
        var base = recoverableRocket();
        var command = base.nodes().get(2);
        var other = new RecoveryPlan(Target.DOWNRANGE, 20);
        var joined = new ShipDesign(List.of(base.nodes().getFirst(), command.withRecovery(HOME),
                command.withRecovery(other)), base.links(), base.stageCount());
        assertEquals(1, RecoveryPlan.sections(joined).getFirst().command());
        var fitted = RecoveryPlan.fit(joined);
        assertEquals(HOME, fitted.nodes().get(1).recovery());
        assertEquals(RecoveryPlan.NONE, fitted.nodes().get(2).recovery());
        assertSame(fitted, RecoveryPlan.fit(fitted));
    }

    @Test
    public void aTankEditThatClampsAnotherNodeNeedsTheWholeLayout() {
        var base = recoverableRocket();
        var before = RecoveryPlan.sections(base).getFirst().apply(base, HOME);
        var smaller = before.replaceHull(1, node(0, 0, 0, 0));
        assertEquals(20, smaller.nodes().get(2).recovery().reserveKg());
        assertTrue(OrbitalEditNetworking.changedOtherPlans(before, smaller, 1));
        assertFalse(OrbitalEditNetworking.changedOtherPlans(before, smaller, 2));
        var restored = smaller.replaceHull(1, before.nodes().get(1));
        assertEquals(20, restored.nodes().get(2).recovery().reserveKg());
        assertFalse(OrbitalEditNetworking.changedOtherPlans(smaller, restored, 1));
    }

    @Test
    public void planSurvivesNodeStorageStageChangesAndBothPatchDirections() {
        var before = recoverableRocket();
        var after = RecoveryPlan.sections(before).getFirst().apply(before, HOME);
        var edited = after.nodes().get(2);
        assertEquals(HOME, edited.withStages(1, -1).recovery());
        assertEquals(HOME, edited.reframe(PartPose.ROOT, stage -> stage + 1).recovery());
        assertEquals(after, AssemblyDesignPatch.between(before, after).apply(before));
        assertEquals(before, AssemblyDesignPatch.between(after, before).apply(after));
        for (var node : List.of(edited, before.nodes().get(2))) {
            var tag = ShipDesign.Node.CODEC.encodeStart(NbtOps.INSTANCE, node).getOrThrow();
            assertEquals(node.recovery().enabled(), NbtOps.INSTANCE.get(tag, "recovery").isSuccess());
            assertEquals(node.recovery(), ShipDesign.Node.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().recovery());
        }
    }

    @Test
    public void confirmationAcceptsOldMessagesAndRejectsForgedNodeAndFuelValues() {
        var design = recoverableRocket();
        var stages = List.of(new NodeStages(0, -1), new NodeStages(0, -1), new NodeStages(0, -1));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var plans : List.of(Map.<Integer, RecoveryPlan>of(), Map.of(2, HOME))) {
                var packet = new ConfirmHull(1, 2, 2, stages, List.of(1, -1), Map.of(), plans);
                ConfirmHull.CODEC.encode(buffer, packet);
                var decoded = ConfirmHull.CODEC.decode(buffer);
                assertEquals(packet, decoded);
                assertFalse(buffer.isReadable());
                assertEquals(plans.getOrDefault(2, RecoveryPlan.NONE), decoded.apply(design).nodes().get(2).recovery());
            }
        } finally {
            buffer.release();
        }
        for (var invalid : List.of(Map.of(0, HOME), Map.of(1, HOME), Map.of(2, RecoveryPlan.NONE),
                Map.of(2, new RecoveryPlan(Target.DOWNRANGE, -1)), Map.of(2, new RecoveryPlan(Target.HOME, 61)))) {
            assertNull(new ConfirmHull(1, 2, 2, stages, List.of(1, -1), Map.of(), invalid).apply(design));
        }
    }

    @Test
    public void laterSeparationDoesNotTakeControlOfAnEarlierFragment() {
        var base = recoverableRocket();
        var nodes = new ArrayList<>(base.nodes());
        nodes.set(2, nodes.get(2).withRecovery(new RecoveryPlan(Target.HOME, 15)));
        var multi = new ShipDesign(nodes, List.of(link(0, 1, 1), link(1, 2, 2)), 3);
        var state = new ShipFlightState(multi, ShipPropellantData.EMPTY, bits(), 0);
        assertEquals(-1, state.recoveryCommand(new int[]{-1, 0, 1}, 1));
        assertEquals(-1, state.recoveryCommand(new int[]{0, 1, -1}, 2));
        assertEquals(0, state.recoveryCommand(new int[]{-1, -1, 0}, 2));
        assertEquals(20, state.fuelTransfer().fuelForNode(2), 0);
        assertEquals(160, state.remainingFuel(), 0);
    }

    @Test
    public void removingTankClampsReserveBeforeUndoAndSave() {
        var base = recoverableRocket();
        var planned = RecoveryPlan.sections(base).getFirst().apply(base, HOME);
        assertSame(planned, RecoveryPlan.fit(planned));
        var changed = new ShipDesign(List.of(planned.nodes().getFirst(), planned.nodes().get(2)),
                List.of(link(0, 1, 1)), 2);
        var limited = RecoveryPlan.fit(changed);
        assertEquals(new RecoveryPlan(Target.HOME, 20), limited.nodes().get(1).recovery());
        assertEquals(planned, AssemblyDesignPatch.between(limited, planned).apply(limited));
        assertEquals(limited, AssemblyDesignPatch.between(planned, limited).apply(planned));
    }

    @Test
    public void warningIsEdgeTriggeredAndRearmsAfterRefuelling() {
        var rocket = recoverableRocket();
        var design = RecoveryPlan.sections(rocket).getFirst().apply(rocket, HOME);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, bits(), 0);
        assertEquals(-1, state.crossedRecoveryReserve());
        state.setFuel(1, 10);
        assertEquals(30, state.crossedRecoveryReserve());
        assertEquals(-1, state.crossedRecoveryReserve());
        state.setFuel(1, 12);
        assertEquals(-1, state.crossedRecoveryReserve());
        state.setFuel(2, 0);
        assertEquals(30, state.crossedRecoveryReserve());
        var reloaded = new ShipFlightState(design, state.savePropellant(), bits(), 0);
        assertEquals(-1, reloaded.crossedRecoveryReserve());
    }
}
