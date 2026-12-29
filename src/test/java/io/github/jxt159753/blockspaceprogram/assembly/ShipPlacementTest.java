package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

public class ShipPlacementTest {
    private static final BlockPos DECK_CENTER = new BlockPos(1, 0, 1);
    private static BlockState noseCone;
    private static Part tank;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            noseCone = Registry.register(registry, "bsp_test:placement_nose_cone",
                    new NoseConeBlock(BlockBehaviour.Properties.of())).defaultBlockState()
                    .setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.CONE);
        } finally {
            registry.freeze();
        }
        tank = ProceduralTank.create(4, 4, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
    }

    @Test
    public void landingThrusterFitsEveryHullSideWithTheSamePoseInWorldAndAtTheTable() throws IOException {
        var part = PartFixtures.template("landing_thruster");
        assertTrue(ShipPlacement.sources(part, true).isEmpty());
        var source = ShipPlacement.sources(part, false).getFirst();
        var before = deck(false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var cell = DECK_CENTER.relative(side);
            var contact = Vec3.atCenterOf(cell).relative(side, 0.5);
            var request = new ShipPlacement.Request(0, -1, source.marker(), side, source.normal(), contact, 0, 1);
            var placed = ShipPlacement.place(before, part, request);
            assertPlacement(before, placed, List.of(0), 0);
            var node = placed.candidates().getFirst();
            assertEquals(side.getOpposite(), node.pose().rotation().rotate(source.normal()));
            assertEquals(Direction.DOWN, node.pose().rotation().rotate(part.engines().getFirst().outlet().exhaust()));
            assertEquals(contact, node.point(part.connectors().getFirst().center()));
            var world = WorldPartPlacement.blockPlacement(part, cell, side);
            assertEquals(node.pose().position(), world.origin());
            assertEquals(node.pose().rotation(), world.rotation());
            assertEquals(node.bounds(), world.bounds());
        }
    }

    @Test
    public void uprightMountLeavesStackEnginesAndSidewaysOutletsAlone() throws IOException {
        var mount = PartFixtures.template("landing_thruster");
        var sideways = new PartEngine(new PartEngine.Outlet(new Vec3(0.5, 0.5, 1), Direction.SOUTH),
                mount.engines().getFirst().performance(), 0);
        var custom = new Part(mount.size(), mount.properties(), mount.centerOfMass(), mount.inertia(), mount.types(),
                mount.connectors(), List.of(sideways), mount.displayModel(), mount.name(), List.of(), List.of(), List.of());
        for (var part : List.of(PartFixtures.template("small_engine"), custom)) {
            var world = WorldPartPlacement.blockPlacement(part, BlockPos.ZERO, Direction.EAST);
            assertEquals(OctahedralGroup.IDENTITY, world.rotation());
            assertEquals(new Vec3(1, 0, 0), world.origin());
        }
    }

    @Test
    public void fourLandingThrustersLeaveTheTankBottomClearAndProduceTwelveKilonewtons() throws IOException {
        var part = PartFixtures.template("landing_thruster");
        var before = new ShipDesign(List.of(ShipDesign.Node.placed(tank, PartPose.ROOT)), List.of(), 1);
        var source = ShipPlacement.sources(part, false).getFirst();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var contact = tank.centerOfMass().relative(side, 0.5);
            var request = new ShipPlacement.Request(0, -1, source.marker(), side, source.normal(), contact, 0, 4);
            var result = ShipPlacement.place(before, part, request);
            assertPlacement(before, result, Collections.nCopies(4, 0), 0);
            for (var node : result.candidates()) {
                var outlet = node.engines().getFirst().outlet();
                assertEquals(Direction.DOWN, node.pose().rotation().rotate(outlet.exhaust()));
                assertEquals(0, node.point(outlet.point()).y(), 0);
                assertEquals(1, node.bounds().getCenter().distanceTo(tank.centerOfMass()), 0);
            }
            assertFalse(ExhaustWarning.blocked(result.design(), 1));
            var stage = StagePerformance.calculate(result.design()).getFirst();
            assertEquals(new Vector3d(0, 12_000, 0), stage.thrust());
            assertTrue(stage.burnTime() > 0);

            var rolled = ShipPlacement.place(before, part, new ShipPlacement.Request(0, -1, source.marker(),
                    side, source.normal(), contact, 1, 1));
            assertPlacement(before, rolled, List.of(0), 0);
            assertEquals(ShipPlacement.turn(Direction.DOWN, side, 1),
                    rolled.candidates().getFirst().pose().rotation().rotate(Direction.DOWN));
        }
    }

    @Test
    public void skipsMissingStackTargetsWithOrWithoutANoseCone() {
        for (boolean withNose : List.of(false, true)) {
            var before = mountTanks(deck(withNose), DECK_CENTER.east(), Direction.DOWN, 1);
            int target = before.nodes().size() - 1;
            for (int symmetry : List.of(2, 4)) {
                assertStackPlacement(before, target, symmetry, 1);
            }
        }
    }

    @Test
    public void matchesEveryStackTargetWithOrWithoutANoseCone() {
        for (boolean withNose : List.of(false, true)) {
            var deck = deck(withNose);
            for (int symmetry : List.of(2, 4)) {
                var before = mountTanks(deck, DECK_CENTER.east(), Direction.DOWN, symmetry);
                assertStackPlacement(before, deck.nodes().size(), symmetry, symmetry);
            }
        }
    }

    @Test
    public void matchesAvailableStackTargetsWhenOtherMirrorsAreMissing() {
        var deck = deck(true);
        var before = mountTanks(deck, DECK_CENTER.east(), Direction.DOWN, 2);
        assertStackPlacement(before, deck.nodes().size(), 4, 2);
    }

    @Test
    public void attachesSurfaceMirrorsOnlyToParts() {
        var deck = deck(true);
        int target = deck.nodes().size();
        var before = mountTanks(deck, DECK_CENTER.east().south(), Direction.UP, 1);
        var part = PartFixtures.box(new BlockPos(1, 1, 1));
        var request = new ShipPlacement.Request(target, -1, -1, Direction.EAST, Direction.WEST,
                new Vec3(3, 1.5, 2.5), 0, 2);

        // The west mirror fits the nose cone's bounding face, but needs a real part there.
        var missing = ShipPlacement.place(before, part, request);
        assertPlacement(before, missing, List.of(target), 1);

        var withMirrorTarget = mountTanks(before, DECK_CENTER.west().north(), Direction.UP, 1);
        var matched = ShipPlacement.place(withMirrorTarget, part, request);
        assertPlacement(withMirrorTarget, matched, List.of(target, target + 1), 0);
        assertEquals(new Vec3(-0.5, 1.5, 0.5), matched.candidates().getLast().bounds().getCenter());
        assertTrue(matched.design().links().getLast().surface());
    }

    private static ShipDesign deck(boolean withNose) {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var cell : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(2, 0, 2))) {
            blocks.put(cell.immutable(), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        if (withNose) {
            blocks.put(DECK_CENTER.above(), noseCone);
        }
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(DECK_CENTER),
                HullAssembly.AttachedParts.EMPTY, Map.of(), 384, ShipDesign.MAX_HULL_NODES, false, true,
                (marker, shell, cells, blocked) -> {});
        assertNull(layout.error());
        assertEquals(withNose ? 2 : 1, layout.design().nodes().size());
        return layout.design();
    }

    private static ShipDesign mountTanks(ShipDesign before, BlockPos cell, Direction outward, int symmetry) {
        var request = new ShipPlacement.Request(0, -1, -1, outward, outward.getOpposite(),
                Vec3.atCenterOf(cell).relative(outward, 0.5), 0, symmetry);
        var result = ShipPlacement.place(before, tank, request);
        assertPlacement(before, result, Collections.nCopies(symmetry, 0), 0);
        return result.design();
    }

    private static void assertStackPlacement(ShipDesign before, int firstTarget, int symmetry, int placed) {
        var request = new ShipPlacement.Request(firstTarget, 0, 1, Direction.DOWN, Direction.UP, Vec3.ZERO, 0, symmetry);
        var result = ShipPlacement.place(before, tank, request);
        assertPlacement(before, result, IntStream.range(firstTarget, firstTarget + placed).boxed().toList(), symmetry - placed);
        for (int i = 0; i < placed; i++) {
            var link = result.design().links().get(before.links().size() + i);
            var target = before.nodes().get(link.first().node());
            assertFalse(link.surface());
            assertEquals(0, link.first().marker());
            assertEquals(1, link.second().marker());
            assertEquals(target.bounds().getCenter().add(0, -1, 0), result.candidates().get(i).bounds().getCenter());
        }
    }

    private static void assertPlacement(ShipDesign before, ShipPlacement.Result result, List<Integer> targets, int skipped) {
        assertNull(result.error());
        assertEquals(skipped, result.skippedMirrors());
        assertEquals(targets.size(), result.candidates().size());
        assertEquals(before.nodes().size() + targets.size(), result.design().nodes().size());
        var added = result.design().links().subList(before.links().size(), result.design().links().size());
        assertEquals(targets, added.stream().map(Link::first).map(Endpoint::node).toList());
        assertTrue(result.design().isValidLayout());
    }
}
