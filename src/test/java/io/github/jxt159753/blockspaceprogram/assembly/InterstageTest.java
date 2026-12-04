package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.CombustionChamberBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.NozzleSegmentBlock;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class InterstageTest {
    private static BlockState separator;
    private static BlockState tank;
    private static BlockState nozzle;
    private static BlockState chamber;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            separator = Registry.register(registry, "bsp_test:interstage_fixture_separator",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION)).defaultBlockState();
            tank = Registry.register(registry, "bsp_test:interstage_fixture_tank", new FuelTankBlock(BlockBehaviour.Properties.of()))
                    .defaultBlockState().setValue(FuelTankBlock.TANK_SHAPE, Shape.SMOOTH);
            nozzle = Registry.register(registry, "bsp_test:interstage_fixture_nozzle",
                    new NozzleSegmentBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            chamber = Registry.register(registry, "bsp_test:interstage_fixture_chamber",
                    new CombustionChamberBlock(BlockBehaviour.Properties.of())).defaultBlockState();
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void matchesSquareDecksAndSkipsSideCuts() {
        var bay = rocket(3, 3, false, false);
        assertProfile(bay, 1.5, 1.5);
        assertEquals(282.7433388230814, bay.options().getFirst().shell().shell().mass(), 1e-9);
        assertProfile(rocket(5, 3, false, false), 2.5, 1.5);
        assertProfile(rocket(5, 5, true, false), 2.5, 2.5);
        assertProfile(rocket(4, 4, false, false), 2, 2);
        var side = new LinkedHashMap<BlockPos, BlockState>();
        side.put(BlockPos.ZERO, separator.setValue(BlockStateProperties.FACING, Direction.EAST));
        side.put(BlockPos.ZERO.east(), Blocks.SMOOTH_STONE.defaultBlockState());
        var design = layout(side, BlockPos.ZERO.east(), List.of(engine(1, 0, 0)));
        assertTrue(Interstage.find(design, side, BlockPos.ZERO).isEmpty());
    }

    @Test
    public void takesCornerRadiiForIrregularAndOffsetDecks() {
        var fixture = rocket(3, 3, false, false, blocks -> {
            blocks.remove(new BlockPos(1, 0, 1));
            blocks.keySet().removeIf(pos -> pos.getY() == 4);
            for (int x = 0; x <= 2; x++) {
                for (int z = -1; z <= 1; z++) {
                    blocks.put(new BlockPos(x, 4, z), tank);
                }
            }
        });
        assertProfile(fixture, Math.hypot(1.5, 1.5), Math.hypot(2.5, 1.5));
        assertNull(fixture.options().getFirst().fallbackBlock());
    }

    @Test
    public void widensAroundChambersButFitsRoundNozzlesAndSmoothTankLayers() {
        var wide = rocket(3, 3, false, false, blocks -> {
            blocks.put(BlockPos.ZERO.above(2), nozzle);
            layer(blocks, 3, 3, chamber);
        });
        assertProfile(wide, Math.hypot(1.5, 1.5), Math.hypot(1.5, 1.5));
        assertEquals(new BlockPos(-1, 3, -1), wide.options().getFirst().fallbackBlock());

        var round = rocket(3, 3, false, false, blocks -> {
            layer(blocks, 2, 3, nozzle);
            blocks.put(BlockPos.ZERO.above(3), chamber);
        });
        assertProfile(round, 1.5, 1.5);
        assertNull(round.options().getFirst().fallbackBlock());

        for (var shape : List.of(Shape.SMOOTH, Shape.HIDDEN)) {
            var smooth = rocket(3, 3, false, false, blocks ->
                    layer(blocks, 2, 3, tank.setValue(FuelTankBlock.TANK_SHAPE, shape)));
            assertProfile(smooth, 1.5, 1.5);
            assertNull(smooth.options().getFirst().fallbackBlock());
        }

        var box = rocket(3, 3, false, false, blocks -> layer(blocks, 2, 3, nozzle));
        assertProfile(box, Math.hypot(1.5, 1.5), Math.hypot(1.5, 1.5));
        assertEquals(new BlockPos(-1, 2, -1), box.options().getFirst().fallbackBlock());
    }

    @Test
    public void choosesDeckColorByCountThenId() {
        var red = tank.setValue(ConnectedHullBlock.COLOR, DyeColor.RED);
        var blue = tank.setValue(ConnectedHullBlock.COLOR, DyeColor.BLUE);
        var majority = rocket(3, 3, false, false, blocks -> {
            layer(blocks, 0, 3, red);
            blocks.put(new BlockPos(-1, 0, -1), tank);
        });
        assertEquals(DyeColor.RED, majority.options().getFirst().shell().shell().interstageColor());

        var tie = rocket(3, 3, false, false, blocks -> {
            layer(blocks, 0, 3, Blocks.SMOOTH_STONE.defaultBlockState());
            blocks.put(BlockPos.ZERO, red);
            blocks.put(BlockPos.ZERO.east(), blue);
        });
        assertEquals(DyeColor.BLUE, tie.options().getFirst().shell().shell().interstageColor());

        var white = rocket(3, 3, false, false, blocks -> {
            layer(blocks, 0, 3, Blocks.SMOOTH_STONE.defaultBlockState());
            blocks.put(BlockPos.ZERO, red);
            blocks.put(BlockPos.ZERO.east(), tank);
        });
        assertEquals(DyeColor.WHITE, white.options().getFirst().shell().shell().interstageColor());

        var plain = rocket(3, 3, false, false, blocks -> layer(blocks, 0, 3, Blocks.SMOOTH_STONE.defaultBlockState()));
        assertEquals(DyeColor.WHITE, plain.options().getFirst().shell().shell().interstageColor());
    }

    @Test
    public void reportsEngineBayThatDoesNotFit() {
        var fixture = rocket(3, 3, false, true);
        var option = fixture.options().getFirst();
        assertEquals(Interstage.Status.NO_FIT, option.status());
        assertEquals(fixture.design(), fixture.preview(Set.of()).design());
    }

    @Test
    public void coversTwoSquareMetresOfUpperStageOnEachHorizontalSide() {
        var fixture = rocket(3, 3, false, false);
        var covered = fixture.preview(Set.of()).design();
        int shell = covered.nodes().size() - 1;
        int upper = covered.links().getFirst().second().node();
        var projection = ShipAerodynamics.project(covered, index -> false);
        var opened = ShipAerodynamics.project(covered, index -> index == shell);
        for (var side : List.of(AeroProjection.Side.POS_X, AeroProjection.Side.NEG_X,
                AeroProjection.Side.POS_Z, AeroProjection.Side.NEG_Z)) {
            assertEquals(6, opened.exposedArea(side, upper), 0);
            assertEquals(4, projection.exposedArea(side, upper), 0);
        }
        assertEquals(fixture.design().partCount(), covered.partCount());
        assertEquals(fixture.design().hullBlockCount(), covered.hullBlockCount());
        assertTrue(covered.components(Set.of(0)).stream().anyMatch(nodes -> nodes.containsAll(List.of(0, shell))));
        var disabled = fixture.preview(Set.of(fixture.options().getFirst().id()));
        assertEquals(fixture.design(), disabled.design());
        assertEquals(Interstage.Status.OFF, disabled.statuses().get(0));
    }

    @Test
    public void roundTripsBlueprintAndFlightLayoutAndDropsOnlyInvalidShell() {
        var fixture = rocket(3, 3, false, false, blocks -> {
            layer(blocks, 0, 3, tank.setValue(ConnectedHullBlock.COLOR, DyeColor.RED));
            layer(blocks, 3, 3, chamber);
        });
        var assembled = fixture.preview(Set.of()).design();
        var layout = assembled.subset(List.of(0, 2, 1), Set.of(), BlockPos.ZERO);
        assertTrue(layout.isValid());
        var encoded = (CompoundTag) ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, layout).getOrThrow();
        var shell = encoded.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).getCompound("shell");
        assertEquals(Set.of("kind", "profile", "mass", "color"), shell.getAllKeys());
        assertEquals("red", shell.getString("color"));
        assertEquals(layout, ShipDesign.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var state = new AssemblyNetworking.State(1, 2, layout, "", 0, null, 0, 0, Map.of(),
                    Map.of(0, Interstage.Status.ON), List.of(), Map.of(0, fixture.options().getFirst().fallbackBlock()));
            AssemblyNetworking.State.CODEC.encode(buffer, state);
            assertEquals(state, AssemblyNetworking.State.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }

        var fairing = shell.copy();
        fairing.putString("kind", "fairing");
        assertTrue(RevolvedShell.CODEC.parse(NbtOps.INSTANCE, fairing).error().isPresent());
        shell.remove("color");
        var legacy = ShipDesign.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow().nodes().get(1).shell();
        assertEquals(layout.nodes().get(1).shell().profile(), legacy.profile());
        assertEquals(DyeColor.WHITE, legacy.interstageColor());

        shell.put("profile", new ListTag());
        var recovered = ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        assertEquals(fixture.design().nodes(), recovered.nodes());
        assertEquals(fixture.design().links(), recovered.links());
        assertNotNull(recovered.sourceNodes());
        assertEquals(List.of(0, 2), recovered.sourceNodes().retained());
        var damage = new BitSet();
        damage.set(1, 3);
        var expected = new BitSet();
        expected.set(1);
        assertEquals(expected, recovered.sourceNodes().remap(damage));
    }

    @Test
    public void dropsThreeInvalidShellsAndRetainsStagesAndFlightState() {
        var expected = rocket(3, 3, false, false).preview(Set.of()).design();
        var interstage = expected.nodes().getLast();
        var fairingProfile = RevolvedProfile.fairing(2, List.of(), 1).profile();
        var fairing = RevolvedShell.fairing(fairingProfile, ShellMaterial.get(Kind.FAIRING), Style.OGIVE, 1);
        var root = expected.nodes().getFirst();
        var fairingNode = Node.shell(fairing, root.pose().position());
        var nodes = List.of(root, interstage, expected.nodes().get(1), fairingNode, fairingNode, interstage);

        int[] savedIndices = {0, 2, 5};
        var links = new ArrayList<>(ShipDesign.remapLinks(expected.links(), savedIndices, Set.of()));
        var interstageLink = links.getLast();
        links.add(interstageLink.withNodes(interstageLink.first().node(), 1));
        var hullAnchor = new Endpoint(0, -1, Direction.UP, Vec3.ZERO);
        for (int index : new int[]{3, 4}) {
            links.add(new Link(hullAnchor, new Endpoint(index, -1, Direction.DOWN, Vec3.ZERO), true, true, 0));
        }
        var saved = new ShipDesign(nodes, links, expected.stageCount());
        var encoded = (CompoundTag) ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
        var savedNodes = encoded.getList("nodes", Tag.TAG_COMPOUND);
        savedNodes.getCompound(1).getCompound("shell").remove("mass");
        savedNodes.getCompound(3).getCompound("shell").remove("fairing_style");
        savedNodes.getCompound(4).getCompound("shell").getList("profile", Tag.TAG_COMPOUND).remove(0);

        var recovered = ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        assertEquals(recovered, ShipDesign.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
        assertEquals(expected.nodes(), recovered.nodes());
        assertEquals(expected.links(), recovered.links());
        assertEquals(expected.stageCount(), recovered.stageCount());
        var source = recovered.sourceNodes();
        assertNotNull(source);
        assertEquals(List.of(0, 2, 5), source.retained());

        var flightState = new CompoundTag();
        flightState.putLongArray("DamagedParts", new long[]{(1L << 1) | (1L << 4) | (1L << 5)});
        flightState.putLongArray("RetractedLandingLegs", new long[]{1L << 2});
        assertEquals(BitSet.valueOf(new long[]{1L << 2}), source.remap(AssembledShipEntity.readDamagedParts(flightState)));
        assertEquals(BitSet.valueOf(new long[]{1L << 1}), AssembledShipEntity.readRetractedLandingLegs(flightState, source));
    }

    private static void assertProfile(Fixture fixture, double lower, double upper) {
        assertEquals(1, fixture.options().size());
        var assembled = fixture.preview(Set.of()).design();
        var shell = assembled.nodes().getLast().shell();
        assertEquals(List.of(new Ring(0, lower), new Ring(3, upper)), shell.profile().rings());
        assertEquals(shell.profile().area(false) * 10, shell.mass(), 1e-12);
    }

    private static Fixture rocket(int lower, int upper, boolean quad, boolean obstructed) {
        return rocket(lower, upper, quad, obstructed, blocks -> {});
    }

    private static Fixture rocket(int lower, int upper, boolean quad, boolean obstructed,
            Consumer<Map<BlockPos, BlockState>> customize) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        layer(blocks, 0, lower, tank);
        blocks.put(BlockPos.ZERO.above(), separator.setValue(BlockStateProperties.FACING, Direction.UP));
        var engines = new ArrayList<PartEngine>();
        for (int y = 2; y <= 3; y++) {
            blocks.put(BlockPos.ZERO.above(y), stone);
        }
        if (quad) {
            for (int x : new int[]{-1, 1}) {
                for (int z : new int[]{-1, 1}) {
                    blocks.put(new BlockPos(x, 2, z), stone);
                    blocks.put(new BlockPos(x, 3, z), stone);
                    engines.add(engine(x, 2, z));
                }
            }
        } else {
            engines.add(engine(0, 2, 0));
        }
        if (obstructed) {
            for (int x = 1; x <= 3; x++) {
                blocks.put(new BlockPos(x, 3, 0), stone);
            }
        }
        layer(blocks, 4, upper, tank);
        blocks.put(BlockPos.ZERO.above(5), stone);
        customize.accept(blocks);
        var design = layout(blocks, BlockPos.ZERO.above(5), engines);
        return new Fixture(design, Interstage.find(design, blocks, BlockPos.ZERO));
    }

    private static void layer(Map<BlockPos, BlockState> blocks, int y, int width, BlockState state) {
        for (int x = -width / 2; x < -width / 2 + width; x++) {
            for (int z = -width / 2; z < -width / 2 + width; z++) {
                blocks.put(new BlockPos(x, y, z), state);
            }
        }
    }

    private static PartEngine engine(int x, int y, int z) {
        return new PartEngine(new PartEngine.Outlet(new Vec3(x + 0.5, y, z + 0.5), Direction.DOWN),
                new EnginePerformance(1000, 300, 250), 0);
    }

    private static ShipDesign layout(Map<BlockPos, BlockState> blocks, BlockPos pod, List<PartEngine> engines) {
        var partition = HullAssembly.split(blocks);
        var nodes = partition.regions().stream().map(region -> {
            var hull = HullRegion.capture(region, BlockPos.ZERO);
            var node = Node.hull(hull, BlockPos.ZERO);
            if (!region.containsKey(pod)) {
                return node;
            }
            var saved = (CompoundTag) HullRegion.CODEC.encodeStart(NbtOps.INSTANCE, hull).getOrThrow();
            saved.getList("palette", Tag.TAG_COMPOUND).getCompound(0).putBoolean("command_seat", true);
            var summary = saved.getCompound("summary");
            var types = new ListTag();
            types.add(StringTag.valueOf(PartType.ENGINE.getSerializedName()));
            types.add(StringTag.valueOf(PartType.COMMAND_POD.getSerializedName()));
            summary.put("types", types);
            summary.put("engines", PartEngine.CODEC.listOf().encodeStart(NbtOps.INSTANCE, engines).getOrThrow());
            return Node.hull(HullRegion.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow(), BlockPos.ZERO).withStages(1, -1);
        }).toList();
        var links = new ArrayList<Link>();
        partition.cuts().forEach((pair, cut) -> {
            var face = cut.iterator().next();
            links.add(new Link(new Endpoint(pair.first(), -1, face.normal(), face.center()),
                    new Endpoint(pair.second(), -1, face.normal().getOpposite(), face.center()), true, true, 1, List.copyOf(cut)));
        });
        return new ShipDesign(nodes, links, 2);
    }

    private record Fixture(ShipDesign design, List<Interstage.Option> options) {
        Interstage.Preview preview(Set<BlockPos> disabled) {
            return Interstage.preview(design, options, disabled);
        }
    }
}
