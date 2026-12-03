package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class PlaneSeparationTest {
    private static BlockState marker;
    private static BlockState tank;
    private static BlockState separatorTank;
    private static BlockState shroud;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            marker = Registry.register(registry, "bsp_test:separation_interface",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION)).defaultBlockState();
            tank = Registry.register(registry, "bsp_test:fuel_tank",
                    new FuelTankBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            separatorTank = Registry.register(registry, "bsp_test:separator_tank",
                    new SeparatorTankBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            shroud = Registry.register(registry, "bsp_test:interstage_shroud",
                    new InterstageShroudBlock(BlockBehaviour.Properties.of())).defaultBlockState();
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void smoothTankShellsFollowTheCutAndOnlyHidePlotBlocks() {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var smooth = tank.setValue(FuelTankBlock.TANK_SHAPE, Shape.SMOOTH);
        var separator = separatorTank.setValue(FuelTankBlock.TANK_SHAPE, Shape.SMOOTH);
        for (int y = 0; y < 6; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    structure.put(new BlockPos(x, y, z), x == 0 && z == 0 && y == 2 ? separator : smooth);
                }
            }
        }
        var partition = HullAssembly.split(structure);
        assertEquals(2, partition.regions().size());
        assertEquals(9, partition.cuts().values().iterator().next().size());
        var nodes = partition.regions().stream().map(region -> ShipDesign.Node.hull(
                HullRegion.capture(region, BlockPos.ZERO), BlockPos.ZERO)).toList();
        var design = new ShipDesign(nodes, List.of(), 1);
        var layout = SmoothTankHulls.layout(design);
        assertEquals(structure.keySet(), layout.covered());
        assertEquals(List.of(2, 2), layout.shells().stream().map(tank -> tank.shell().profile().rings().size()).toList());
        var source = new LinkedHashMap<BlockPos, SolidBlock>();
        structure.forEach((pos, state) -> source.put(pos, new SolidBlock(state, 57)));
        var plot = SmoothTankHulls.plotBlocks(design, source);
        plot.forEach((pos, block) -> {
            assertEquals(Shape.HIDDEN, FuelTankBlock.shape(block.state()));
            assertEquals(57, block.mass(), 0);
            assertEquals(Shape.SMOOTH, FuelTankBlock.shape(source.get(pos).state()));
            assertEquals(structure.get(pos), FuelTankBlock.visibleState(block.state()));
        });
    }

    @Test
    public void planeCutsAllTwentyFiveFacesFromOneMarker() {
        var partition = HullAssembly.split(plane(false, false));
        assertEquals(2, partition.regions().size());
        assertEquals(1, partition.cuts().size());
        assertEquals(25, partition.cuts().values().iterator().next().size());
        assertEquals(partition.owners().get(new BlockPos(-2, 0, -2)), partition.owners().get(BlockPos.ZERO));
        assertNull(partition.bypass());
    }

    @Test
    public void moatStopsThePlaneAtTheAirRing() {
        var structure = plane(true, false);
        var partition = HullAssembly.split(structure);
        assertEquals(1, partition.regions().size());
        assertTrue(partition.cuts().isEmpty());
        assertEquals(BlockPos.ZERO, partition.bypass());
        assertEquals(25, warnings(structure, partition).size());
    }

    @Test
    public void bayShroudsStayWithLowerTankAndShareItsCut() {
        var structure = engineBay(marker);
        var partition = HullAssembly.split(structure);
        assertEquals(2, partition.regions().size());
        assertEquals(1, partition.cuts().size());
        assertNull(partition.bypass());
        var lower = partition.owners().get(new BlockPos(0, 2, 0));
        var shells = structure.entrySet().stream().filter(entry -> entry.getValue() == shroud).toList();
        assertEquals(24, shells.size());
        shells.forEach(shell -> assertEquals(lower, partition.owners().get(shell.getKey())));
        var faces = partition.cuts().values().iterator().next();
        assertEquals(17, faces.size());
        assertTrue(faces.contains(new CutFace(new BlockPos(-1, 5, -1), Direction.UP)));
        assertTrue(faces.contains(new CutFace(new BlockPos(1, 4, 0), Direction.WEST)));
        assertTrue(warnings(structure, partition).isEmpty());
    }

    @Test
    public void bypassReportsTheUnstagedEngineBayContacts() {
        var structure = engineBay(Blocks.IRON_BLOCK.defaultBlockState());
        var partition = HullAssembly.split(structure);
        assertEquals(1, partition.regions().size());
        assertTrue(partition.cuts().isEmpty());
        assertNotNull(partition.bypass());
        assertEquals(20, warnings(structure, partition).size());
    }

    @Test
    public void boosterUsesTheWholeSideOfTheSeparatorTank() {
        var partition = HullAssembly.split(boosters(false));
        assertEquals(List.of(36, 24), partition.regions().stream().map(Map::size).toList());
        var faces = partition.cuts().values().iterator().next();
        assertEquals(12, faces.size());
        assertTrue(faces.stream().allMatch(face -> face.normal() == Direction.EAST && face.block().getX() == 0));
        assertNull(partition.bypass());
    }

    @Test
    public void crossingAlsoCutsTheBoosterAtTheCorePlane() {
        var partition = HullAssembly.split(boosters(true));
        assertEquals(List.of(18, 12, 18, 12), partition.regions().stream().map(Map::size).toList());
        assertEquals(4, partition.cuts().size());
        assertEquals(27, partition.cuts().values().stream().mapToInt(Set::size).sum());
        assertNotEquals(partition.owners().get(new BlockPos(2, 1, 0)), partition.owners().get(new BlockPos(2, 2, 0)));
        assertTrue(partition.cuts().values().stream().anyMatch(faces -> faces.contains(new CutFace(new BlockPos(2, 1, 0), Direction.UP))));
        assertNull(partition.bypass());
    }

    @Test
    public void legacyFullyMarkedLayerKeepsTheOriginalNodesAndOrderedFaces() {
        var structure = plane(false, true);
        var partition = HullAssembly.split(structure);
        var expectedLower = new LinkedHashMap<BlockPos, BlockState>();
        var expectedUpper = new LinkedHashMap<BlockPos, BlockState>();
        var expectedOwners = new LinkedHashMap<BlockPos, Integer>();
        for (var entry : structure.entrySet()) {
            int layer = entry.getKey().getY();
            (layer == 0 ? expectedLower : expectedUpper).put(entry.getKey(), entry.getValue());
            expectedOwners.put(entry.getKey(), layer);
        }
        var expectedFaces = expectedLower.keySet().stream().map(pos -> new CutFace(pos, Direction.UP)).toList();
        var pair = new HullAssembly.RegionPair(0, 1);
        assertEquals(List.of(expectedLower, expectedUpper), partition.regions());
        assertEquals(expectedOwners, partition.owners());
        assertEquals(List.of(pair), List.copyOf(partition.cuts().keySet()));
        assertEquals(expectedFaces, List.copyOf(partition.cuts().get(pair)));
        assertNull(partition.bypass());
    }

    @Test
    public void capsUseTheNeighborsOfEachSeparatedTankSegment() {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -1; z <= 1; z++) {
                var pos = new BlockPos(x, 0, z);
                structure.put(pos, pos.equals(BlockPos.ZERO) ? separatorTank : tank);
                structure.put(pos.above(), tank);
            }
        }
        var partition = HullAssembly.split(structure);
        assertEquals(2, partition.regions().size());
        assertEquals(15, partition.cuts().values().iterator().next().size());
        assertFalse(FuelTankBlock.connects(separatorTank, tank, Direction.UP));
        assertFalse(FuelTankBlock.connects(tank, separatorTank, Direction.DOWN));
        assertTrue(FuelTankBlock.connects(separatorTank, tank, Direction.EAST));
        for (var face : partition.cuts().values().iterator().next()) {
            assertFalse(partition.regions().getFirst().containsKey(face.block().relative(face.normal())));
            assertFalse(partition.regions().getLast().containsKey(face.block()));
        }
    }

    @Test
    public void stagedShroudStillWarnsAtAnUnlinkedThirdStage() {
        var base = BlockPos.ZERO;
        var structure = Map.of(base, marker, base.above(), marker, base.above(2), tank,
                base.east(), shroud.setValue(BlockStateProperties.FACING, Direction.EAST),
                base.east().above(), shroud, base.east().above(2), shroud);
        var partition = HullAssembly.split(structure);
        assertEquals(3, partition.regions().size());
        assertEquals(List.of(1, 2), partition.cuts().values().stream().map(Set::size).sorted().toList());
        assertEquals(List.of(new CutFace(base.east().above(2), Direction.WEST)), warnings(structure, partition));
    }

    @Test
    public void blueprintAndFlightCodecsPreserveTheSavedFaces() {
        var partition = HullAssembly.split(plane(false, false));
        var bottom = ShipDesign.Node.hull(HullRegion.capture(partition.regions().getFirst(), BlockPos.ZERO), BlockPos.ZERO);
        var top = ShipDesign.Node.hull(HullRegion.capture(partition.regions().getLast(), BlockPos.ZERO), BlockPos.ZERO);
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        var command = new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.COMMAND_POD), List.of(), List.of(), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
        var root = new ShipDesign.Node(command, new PartPose(new BlockPos(0, 8, 0), PartPose.ROOT.rotation()), -1);
        var attachment = new ShipDesign.Link(new ShipDesign.Endpoint(2, -1, Direction.UP, new Vec3(0.5, 2, 0.5)),
                new ShipDesign.Endpoint(0, -1, Direction.DOWN, new Vec3(0.5, 0, 0.5)), true, false, -1);
        var expanded = List.copyOf(partition.cuts().values().iterator().next());
        var anchor = expanded.getFirst();
        for (var faces : List.of(List.of(anchor), expanded)) {
            var link = new ShipDesign.Link(new ShipDesign.Endpoint(1, -1, Direction.UP, anchor.center()),
                    new ShipDesign.Endpoint(2, -1, Direction.DOWN, anchor.center()), true, true, 1, faces);
            var design = new ShipDesign(List.of(root, bottom, top), List.of(attachment, link), 2);
            var blueprint = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            var flight = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            assertEquals(design, ShipDesign.CODEC.parse(NbtOps.INSTANCE, blueprint).getOrThrow());
            assertEquals(design, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, flight).getOrThrow());
        }
    }

    private static List<CutFace> warnings(Map<BlockPos, BlockState> structure, HullAssembly.Partition partition) {
        var faces = partition.cuts().values().stream().flatMap(Set::stream).toList();
        return HullAssembly.bypassedFaces(structure, partition.owners(), faces);
    }

    private static Map<BlockPos, BlockState> plane(boolean moat, boolean allMarked) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var hull = Blocks.SMOOTH_STONE.defaultBlockState();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                structure.put(new BlockPos(x, 0, z), allMarked ? marker : hull);
                structure.put(new BlockPos(x, 1, z), hull);
            }
        }
        structure.put(BlockPos.ZERO, marker);
        if (moat) {
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    if (Math.abs(x) == 4 || Math.abs(z) == 4) {
                        structure.put(new BlockPos(x, 0, z), hull);
                        structure.put(new BlockPos(x, 1, z), hull);
                    }
                }
            }
            for (int x = 2; x <= 4; x++) {
                structure.put(new BlockPos(x, -1, 0), hull);
                structure.put(new BlockPos(x, 2, 0), hull);
            }
        }
        return structure;
    }

    private static Map<BlockPos, BlockState> engineBay(BlockState divider) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var engine = Blocks.IRON_BLOCK.defaultBlockState();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                structure.put(new BlockPos(x, 2, z), tank);
                structure.put(new BlockPos(x, 6, z), tank);
                if (x != 0 || z != 0) {
                    for (int y = 3; y <= 5; y++) {
                        structure.put(new BlockPos(x, y, z), shroud);
                    }
                }
            }
        }
        structure.put(new BlockPos(0, 3, 0), divider);
        structure.put(new BlockPos(0, 4, 0), engine);
        structure.put(new BlockPos(0, 5, 0), engine);
        return structure;
    }

    private static Map<BlockPos, BlockState> boosters(boolean crossing) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -1; z <= 1; z++) {
                    structure.put(new BlockPos(x, y, z), tank);
                }
            }
        }
        structure.put(BlockPos.ZERO, separatorTank.setValue(BlockStateProperties.FACING, Direction.EAST));
        if (crossing) {
            structure.put(new BlockPos(-1, 1, 0), marker);
        }
        return structure;
    }
}
