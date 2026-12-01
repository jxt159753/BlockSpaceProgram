package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void matchesPrototypeProfilesAndSkipsSideCuts() {
        assertProfile(rocket(3, 3, false, false), 3, 3);
        assertProfile(rocket(5, 3, false, false), 5, 3);
        assertProfile(rocket(5, 5, true, false), 5, 5);
        var side = new LinkedHashMap<BlockPos, BlockState>();
        side.put(BlockPos.ZERO, separator.setValue(BlockStateProperties.FACING, Direction.EAST));
        side.put(BlockPos.ZERO.east(), Blocks.SMOOTH_STONE.defaultBlockState());
        var design = layout(side, BlockPos.ZERO.east(), List.of(engine(1, 0, 0)));
        assertTrue(Interstage.find(design, side, BlockPos.ZERO).isEmpty());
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
        var fixture = rocket(3, 3, false, false);
        var assembled = fixture.preview(Set.of()).design();
        var layout = assembled.subset(List.of(0, 2, 1), Set.of(), BlockPos.ZERO);
        assertTrue(layout.isValid());
        var encoded = (CompoundTag) ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, layout).getOrThrow();
        var shell = encoded.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).getCompound("shell");
        assertEquals(Set.of("kind", "profile", "mass"), shell.getAllKeys());
        assertEquals(layout, ShipDesign.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var state = new AssemblyNetworking.State(1, 2, layout, "", 0, null, 0, 0, Map.of(), Map.of(0, Interstage.Status.ON));
            AssemblyNetworking.State.CODEC.encode(buffer, state);
            assertEquals(state, AssemblyNetworking.State.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }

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

    private static void assertProfile(Fixture fixture, int lower, int upper) {
        assertEquals(1, fixture.options().size());
        var assembled = fixture.preview(Set.of()).design();
        var shell = assembled.nodes().getLast().shell();
        assertEquals(List.of(new Ring(0, Math.hypot(lower * 0.5, lower * 0.5)),
                new Ring(3, Math.hypot(upper * 0.5, upper * 0.5))), shell.profile().rings());
        assertEquals(shell.profile().area(false) * 10, shell.mass(), 1e-12);
    }

    private static Fixture rocket(int lower, int upper, boolean quad, boolean obstructed) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        layer(blocks, 0, lower, stone);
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
        layer(blocks, 4, upper, stone);
        blocks.put(BlockPos.ZERO.above(5), stone);
        var design = layout(blocks, BlockPos.ZERO.above(5), engines);
        return new Fixture(design, Interstage.find(design, blocks, BlockPos.ZERO));
    }

    private static void layer(Map<BlockPos, BlockState> blocks, int y, int width, BlockState state) {
        for (int x = -width / 2; x <= width / 2; x++) {
            for (int z = -width / 2; z <= width / 2; z++) {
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
