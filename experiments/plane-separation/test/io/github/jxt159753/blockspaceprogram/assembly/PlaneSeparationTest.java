package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.junit.BeforeClass;
import org.junit.Test;

public class PlaneSeparationTest {
    private static BlockState marker;
    private static BlockState tank;
    private static BlockState separatorTank;
    private static BlockState shroud;

    @BeforeClass
    public static void bootstrap() {
        var blocks = PlaneSeparationTestBlocks.load();
        marker = blocks.marker();
        tank = blocks.tank();
        separatorTank = blocks.separatorTank().setValue(BlockStateProperties.FACING, Direction.EAST);
        shroud = blocks.shroud();
    }

    @Test
    public void cutsAllTwentyFiveFacesFromOneMarker() {
        var partition = HullAssembly.split(PlaneSeparationFixtures.plane(marker, false, false));
        assertEquals(2, partition.regions().size());
        assertEquals(1, partition.cuts().size());
        assertEquals(25, partition.cuts().values().iterator().next().size());
        assertEquals(partition.owners().get(new BlockPos(-2, 0, -2)), partition.owners().get(BlockPos.ZERO));
        assertNull(partition.bypass());
    }

    @Test
    public void airRingStopsPlaneAndLeavesRigidBypass() {
        var partition = HullAssembly.split(PlaneSeparationFixtures.plane(marker, true, false));
        assertEquals(1, partition.regions().size());
        assertTrue(partition.cuts().isEmpty());
        assertEquals(BlockPos.ZERO, partition.bypass());
    }

    @Test
    public void shroudSharesTheEngineBayCutStaysWithLowerTank() {
        var blocks = engineBay(marker);
        var partition = HullAssembly.split(blocks);
        assertEquals(2, partition.regions().size());
        assertEquals(1, partition.cuts().size());
        assertNull(partition.bypass());
        var lower = partition.owners().get(new BlockPos(0, 2, 0));
        var shells = blocks.entrySet().stream().filter(entry -> PlaneSeparationBlocks.isShroud(entry.getValue())).toList();
        assertEquals(24, shells.size());
        shells.forEach(shell -> assertEquals(lower, partition.owners().get(shell.getKey())));
        var faces = partition.cuts().values().iterator().next();
        assertEquals(17, faces.size());
        var canonical = new HashSet<CutFace>();
        faces.forEach(face -> canonical.add(PlaneSeparation.canonicalFace(face.block(), face.normal())));
        assertTrue(canonical.contains(new CutFace(new BlockPos(-1, 5, -1), Direction.UP)));
        assertTrue(canonical.contains(new CutFace(new BlockPos(0, 4, 0), Direction.EAST)));
        assertTrue(PlaneSeparation.shroudBypasses(blocks, canonical).isEmpty());
    }

    @Test
    public void shroudAloneCannotCutAndReportsBypass() {
        var blocks = engineBay(Blocks.IRON_BLOCK.defaultBlockState());
        var partition = HullAssembly.split(blocks);
        assertEquals(1, partition.regions().size());
        assertTrue(partition.cuts().isEmpty());
        assertNotNull(partition.bypass());
        assertEquals(1, PlaneSeparation.shroudBypasses(blocks, Set.of()).size());
    }

    @Test
    public void separatorTankCutsTheWholeBoosterSide() {
        var partition = HullAssembly.split(PlaneSeparationFixtures.boosters(tank, separatorTank, null));
        assertEquals(List.of(36, 24), partition.regions().stream().map(Map::size).toList());
        var faces = partition.cuts().values().iterator().next();
        assertEquals(12, faces.size());
        assertTrue(faces.stream().allMatch(face -> face.normal() == Direction.EAST && face.block().getX() == 0));
        assertNull(partition.bypass());
    }

    @Test
    public void corePlaneAlsoCutsBoosterThatCrossesIt() {
        var partition = HullAssembly.split(PlaneSeparationFixtures.boosters(tank, separatorTank, marker));
        assertEquals(List.of(18, 12, 18, 12), partition.regions().stream().map(Map::size).toList());
        assertEquals(4, partition.cuts().size());
        assertEquals(27, partition.cuts().values().stream().mapToInt(Set::size).sum());
        assertNotEquals(partition.owners().get(new BlockPos(2, 1, 0)), partition.owners().get(new BlockPos(2, 2, 0)));
        assertTrue(partition.cuts().values().stream().anyMatch(faces -> faces.contains(new CutFace(new BlockPos(2, 1, 0), Direction.UP))));
        assertNull(partition.bypass());
    }

    @Test
    public void legacyFullMarkerLayerPreservesRegionsAndOrderedCutFaces() {
        var blocks = PlaneSeparationFixtures.plane(marker, false, true);
        var old = HullAssembly.splitMarkers(blocks);
        var current = HullAssembly.split(blocks);
        assertEquals(old, current);
        assertEquals(old.cuts().values().stream().map(List::copyOf).toList(),
                current.cuts().values().stream().map(List::copyOf).toList());
    }

    @Test
    public void snapshotsCloseBothSidesOfAnExpandedTankCut() {
        var lower = BlockPos.ZERO.east();
        var upper = lower.above();
        var upMarker = separatorTank.setValue(BlockStateProperties.FACING, Direction.UP);
        var connected = tank.setValue(PlaneSeparationBlocks.CONNECTIONS, 63);
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        structure.put(BlockPos.ZERO, upMarker);
        structure.put(BlockPos.ZERO.above(), connected);
        structure.put(lower, connected);
        structure.put(upper, connected);
        var partition = HullAssembly.split(structure);
        int lowMask = PlaneSeparationBlocks.segmentStates(partition.regions().get(0)).get(lower).getValue(PlaneSeparationBlocks.CONNECTIONS);
        int highMask = PlaneSeparationBlocks.segmentStates(partition.regions().get(1)).get(upper).getValue(PlaneSeparationBlocks.CONNECTIONS);
        assertEquals(PlaneSeparationBlocks.sideBit(Direction.WEST), lowMask);
        assertEquals(PlaneSeparationBlocks.sideBit(Direction.WEST), highMask);
    }

    @Test
    public void readsSavedSingleFaceAndExpandedCutListsWithoutRepartitioning() {
        var blueprintCodec = ShipDesign.CODEC;
        var bottom = BlockPos.ZERO;
        var top = bottom.above();
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        // The second contact was rigid in the legacy layout even though the saved cut separates the two nodes.
        // Its CutFace is supplied only in the expanded layout.
        var lowerNode = ShipDesign.Node.hull(HullRegion.capture(Map.of(bottom, marker, bottom.east(), stone), bottom), bottom);
        var upperNode = ShipDesign.Node.hull(HullRegion.capture(Map.of(top, stone, top.east(), stone), bottom), bottom);
        var sample = BakedPart.bake(Map.of(bottom, stone)).orElseThrow();
        var command = new BakedPart(sample.geometry(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.COMMAND_POD), 1, List.of());
        var root = new ShipDesign.Node(command, new PartPose(new BlockPos(0, 8, 0), PartPose.ROOT.rotation()), -1);
        var attachmentPoint = new Vec3(0.5, 2, 0.5);
        var attachment = new ShipDesign.Link(new ShipDesign.Endpoint(2, -1, Direction.UP, attachmentPoint),
                new ShipDesign.Endpoint(0, -1, Direction.DOWN, new Vec3(0.5, 0, 0.5)), true, false, -1);
        var anchor = new CutFace(bottom, Direction.UP);
        for (var faces : List.of(List.of(anchor), List.of(anchor, new CutFace(bottom.east(), Direction.UP)))) {
            var cut = new ShipDesign.Link(new ShipDesign.Endpoint(1, -1, Direction.UP, anchor.center()),
                    new ShipDesign.Endpoint(2, -1, Direction.DOWN, anchor.center()), true, true, 1, faces);
            var design = new ShipDesign(List.of(root, lowerNode, upperNode), List.of(attachment, cut), 2);
            var blueprint = blueprintCodec.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            var flight = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            assertEquals(blueprint, flight);
            assertEquals(design, blueprintCodec.parse(NbtOps.INSTANCE, blueprint).getOrThrow());
            assertEquals(design, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, flight).getOrThrow());
        }
    }

    private static Map<BlockPos, BlockState> engineBay(BlockState divider) {
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        return PlaneSeparationFixtures.engineBay(3, tank, shroud, divider, hull, hull, DyeColor.ORANGE);
    }
}
