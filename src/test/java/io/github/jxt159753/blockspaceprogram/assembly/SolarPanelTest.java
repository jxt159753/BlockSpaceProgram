package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaterniond;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SolarPanelTest {
    private static final double EPS = 1e-9;
    private static final PartSolarPanel.Performance DEFAULT = new PartSolarPanel.Performance(300, 3, 3, 2_000);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void bothFacesProduceByIncidenceAndTheTankDoesNotShadeTheWing() {
        var tankAbove = boxAt(new BlockPos(1, 1, 0));
        for (var design : List.of(designWithWing(), designWithWing(tankAbove))) {
            var panels = new ShipSolarPanels(design);
            var deployed = new BitSet();
            deployed.set(0);
            panels.restore(deployed, new BitSet());
            var damage = new BitSet();
            var attitude = new Quaterniond();
            panels.refresh(0, attitude, damage, () -> new Vec3(0, 1, 0));
            assertEquals(300, panels.generation(), EPS);
            panels.refresh(20, attitude, damage, () -> new Vec3(0, -1, 0));
            assertEquals(300, panels.generation(), EPS);
            panels.refresh(40, attitude, damage, () -> new Vec3(Math.sqrt(3) / 2, 0.5, 0));
            assertEquals(150, panels.generation(), EPS);
            panels.refresh(60, attitude, damage, () -> new Vec3(1, 0, 0));
            assertEquals(0, panels.generation(), EPS);
        }
    }

    @Test
    public void previewChecksTheDeployedWingAndUsesUnobstructedRatings() {
        var tankAbove = ShipSolarPanel.preview(designWithWing(boxAt(new BlockPos(1, 1, 0))));
        assertTrue(tankAbove.conflicts().isEmpty());
        assertEquals(300, tankAbove.bestPower(), EPS);

        var tankInTheWing = ShipSolarPanel.preview(designWithWing(boxAt(new BlockPos(2, 0, 0))));
        assertTrue(tankInTheWing.conflicts().get(0));
        assertEquals(300, tankInTheWing.ratedPower(), EPS);
        assertEquals(300, tankInTheWing.bestPower(), EPS);

        var opposingWing = wingAt(new BlockPos(4, 0, 0), Direction.WEST);
        var overlap = ShipSolarPanel.preview(designWithWing(opposingWing));
        assertEquals(2, overlap.conflicts().cardinality());
        assertEquals(600, overlap.bestPower(), EPS);
    }

    @Test
    public void deploymentAndReversalUseTheSameProgressAndStowInsideTheBlock() {
        double progress = 0;
        for (int tick = 0; tick < 59; tick++) {
            progress = SolarPanelDeployment.progress(progress, true, 0.05, 3);
        }
        assertTrue(progress < 1);
        assertEquals(1, SolarPanelDeployment.progress(progress, true, 0.05, 3), EPS);
        assertEquals(progress - 0.5, SolarPanelDeployment.progress(progress, false, 1.5, 3), EPS);
        var folded = SolarPanelDeployment.sections(0, 3);
        var extended = SolarPanelDeployment.sections(1, 3);
        for (int i = 0; i < 3; i++) {
            assertEquals(-0.5, folded.get(i).along(), EPS);
            assertEquals((i - 1) * 0.125, folded.get(i).normal(), EPS);
            assertEquals(i + 0.5, extended.get(i).along(), EPS);
            assertEquals(0, extended.get(i).normal(), EPS);
        }
    }

    @Test
    public void refreshesOncePerSecondAndWhenWingsStartOrStopProducing() {
        var panels = new ShipSolarPanels(designWithWing());
        var damage = new BitSet();
        var attitude = new Quaterniond();
        var calls = new AtomicInteger();
        Supplier<Vec3> light = () -> {
            calls.incrementAndGet();
            return new Vec3(0, 1, 0);
        };
        panels.refresh(0, attitude, damage, light);
        panels.request(true, damage, panel -> {});
        panels.step(2.95, 0, damage, panel -> {});
        assertFalse(panels.refreshDue(10));
        assertEquals(0, panels.generation(), EPS);
        panels.step(0.05, 0, damage, panel -> {});
        assertTrue(panels.refreshDue(10));
        panels.refresh(10, attitude, damage, light);
        assertEquals(300, panels.generation(), EPS);
        assertEquals(1, calls.get());
        assertFalse(panels.refreshDue(29));
        assertTrue(panels.refreshDue(30));
        panels.refresh(30, attitude, damage, light);

        panels.request(false, damage, panel -> {});
        assertTrue(panels.refreshDue(30));
        panels.refresh(30, attitude, damage, light);
        assertEquals(0, panels.generation(), EPS);
        assertEquals(2, calls.get());

        panels.request(true, damage, panel -> {});
        panels.refresh(30, attitude, damage, light);
        assertEquals(300, panels.generation(), EPS);
        assertTrue(panels.step(0.05, 2_001, damage, panel -> {}));
        assertTrue(panels.refreshDue(31));
        panels.refresh(31, attitude, damage, light);
        assertEquals(0, panels.generation(), EPS);
        assertEquals(3, calls.get());
    }

    private static ShipDesign designWithWing(ShipDesign.Node... extras) {
        var nodes = new ArrayList<ShipDesign.Node>();
        nodes.add(wingAt(BlockPos.ZERO, Direction.EAST));
        nodes.addAll(List.of(extras));
        return new ShipDesign(nodes, List.of(), 1);
    }

    private static ShipDesign.Node wingAt(BlockPos position, Direction facing) {
        var box = PartFixtures.box(new BlockPos(1, 1, 1));
        var mount = new PartSolarPanel(new Vec3(0.5 + 0.5 * facing.getStepX(), 0.5, 0.5),
                facing, Direction.Axis.Y, DEFAULT);
        var part = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), box.types(),
                List.of(), List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of(),
                List.of(mount), Optional.empty());
        return new ShipDesign.Node(part, new PartPose(position.multiply(4), PartPose.ROOT.rotation()), -1);
    }

    private static ShipDesign.Node boxAt(BlockPos position) {
        return new ShipDesign.Node(PartFixtures.box(new BlockPos(1, 1, 1)),
                new PartPose(position.multiply(4), PartPose.ROOT.rotation()), -1);
    }
}
