package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.registries.BaseMappedRegistry;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.joml.Vector3d;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ProbeCoreTest {
    private static MappedRegistry<Block> registry;
    private static Map<TagKey<Block>, List<Holder<Block>>> originalTags;
    private static Map<DataMapType<?, ?>, Object> dataMaps;
    private static DataMapType<?, ?> propertiesMap;
    private static Object originalProperties;

    @BeforeClass
    @SuppressWarnings("unchecked")
    public static void bootstrap() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
        registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        originalTags = new HashMap<>();
        registry.getTags().forEach(entry -> originalTags.put(entry.getFirst(), entry.getSecond().stream().toList()));
        originalTags.putIfAbsent(PartType.COMMAND_SEATS, List.of());
        originalTags.putIfAbsent(PartType.CONTROL_CORES, List.of());
        var tags = new HashMap<>(originalTags);
        tags.put(PartType.COMMAND_SEATS, List.of(Blocks.OAK_STAIRS.builtInRegistryHolder()));
        tags.put(PartType.CONTROL_CORES, List.of(Blocks.IRON_BLOCK.builtInRegistryHolder(),
                Blocks.COPPER_BLOCK.builtInRegistryHolder(), Blocks.OAK_STAIRS.builtInRegistryHolder()));
        registry.bindTags(tags);

        var registrations = new HashMap<ResourceKey<Registry<?>>, Map<ResourceLocation, DataMapType<?, ?>>>();
        BlockPartProperties.register(new RegisterDataMapTypesEvent(registrations));
        propertiesMap = registrations.get(Registries.BLOCK).get(ResourceLocation.parse("blockspaceprogram:part_properties"));
        // Stand in for the data pack loader, then exercise the normal registry lookup in both builders.
        var field = BaseMappedRegistry.class.getDeclaredField("dataMaps");
        field.setAccessible(true);
        dataMaps = (Map<DataMapType<?, ?>, Object>) field.get(registry);
        originalProperties = dataMaps.put(propertiesMap, properties(50));
    }

    @AfterClass
    public static void restore() {
        if (dataMaps != null) {
            if (originalProperties == null) {
                dataMaps.remove(propertiesMap);
            } else {
                dataMaps.put(propertiesMap, originalProperties);
            }
        }
        registry.bindTags(originalTags);
        ShipDockingTest.unloadConfig();
    }

    @Test
    public void storesOnlyNonSeatCorePowerInHullSummary() {
        var structure = Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                BlockPos.ZERO.east(), Blocks.COPPER_BLOCK.defaultBlockState(),
                BlockPos.ZERO.west(), Blocks.OAK_STAIRS.defaultBlockState(),
                BlockPos.ZERO.below(), Blocks.STONE.defaultBlockState());
        var hull = HullRegion.capture(structure, BlockPos.ZERO);
        assertEquals(Set.of(PartType.PROBE_CORE, PartType.COMMAND_POD), hull.summary().types());
        assertEquals(65, hull.summary().properties().controlPower(), 0);
        assertEquals(1, ShipSeat.count(ShipDesign.Node.hull(hull, BlockPos.ZERO)));

        var previous = dataMaps.put(propertiesMap, properties(100));
        try {
            assertEquals(115, HullRegion.capture(structure, BlockPos.ZERO).summary().properties().controlPower(), 0);
            var saved = HullRegion.CODEC.encodeStart(JsonOps.INSTANCE, hull).getOrThrow().getAsJsonObject();
            assertEquals(65, HullRegion.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow()
                    .summary().properties().controlPower(), 0);
            saved.getAsJsonObject("summary").getAsJsonObject("properties").remove("control_power");
            assertEquals(0, HullRegion.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow()
                    .summary().properties().controlPower(), 0);
        } finally {
            dataMaps.put(propertiesMap, previous);
        }
    }

    @Test
    public void coreHullIsAFlightLayoutWithOnlyItsOwnTorque() {
        var core = hullNode(Blocks.IRON_BLOCK);
        var seat = hullNode(Blocks.OAK_STAIRS);
        var structure = hullNode(Blocks.STONE);
        assertTrue(core.isCommandNode());
        assertTrue(seat.isCommandNode());
        assertFalse(structure.isCommandNode());
        assertEquals(0, ShipSeat.count(core));
        assertEquals(1, ShipSeat.count(seat));
        var coreFlight = flight(core);
        assertFalse(coreFlight.isDebris());
        assertTrue(flight(structure).isDebris());
        assertEquals(500, coreFlight.wheelTorque(), 0);
        assertEquals(ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get(), flight(seat).wheelTorque(), 0);
    }

    @Test
    public void referenceUsesFirstSeatExceptWhenThePilotSitsInThatNode() {
        var stairs = Blocks.OAK_STAIRS.defaultBlockState();
        var seats = HullRegion.capture(Map.of(BlockPos.ZERO, stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST),
                BlockPos.ZERO.east(), stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)), BlockPos.ZERO);
        var design = new ShipDesign(List.of(hullNode(Blocks.OAK_STAIRS), ShipDesign.Node.hull(seats, new BlockPos(3, 0, 0))),
                List.of(), 1);
        var elsewhere = ShipControlReference.rotation(design, 1, new ShipSeat(0, 0));
        var unmanned = ShipControlReference.rotation(design, 1, null);
        var sameNode = ShipControlReference.rotation(design, 1, new ShipSeat(1, 1));
        var defaultSeat = ShipControlReference.rotation(design, ShipControlReference.PILOT_SEAT, new ShipSeat(1, 1));
        assertEquals(0, elsewhere.transform(new Vector3d(0, 0, -1)).distance(1, 0, 0), 1e-7);
        assertEquals(elsewhere, unmanned);
        assertEquals(0, sameNode.transform(new Vector3d(0, 0, -1)).distance(-1, 0, 0), 1e-7);
        assertEquals(defaultSeat, sameNode);
    }

    @Test
    public void seatlessReferenceUsesNodeAxesAndRequiresAnUndamagedCommandNode() {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        var core = new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.PROBE_CORE), List.of(), List.of(), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
        var rotation = Arrays.stream(OctahedralGroup.values())
                .filter(value -> value.rotate(Direction.UP) == Direction.DOWN && value.rotate(Direction.NORTH) == Direction.SOUTH
                        && value.rotate(Direction.EAST) == Direction.EAST).findFirst().orElseThrow();
        var node = new ShipDesign.Node(core, new PartPose(new BlockPos(4, 0, 0), rotation), -1);
        var design = new ShipDesign(List.of(hullNode(Blocks.STONE), node), List.of(), 1);
        var damage = new BitSet();
        assertFalse(ShipControlReference.isCandidate(design, damage, 0));
        assertTrue(ShipControlReference.isCandidate(design, damage, 1));
        assertFalse(ShipControlReference.isCandidate(design, damage, 2));
        var reference = ShipControlReference.rotation(design, 1, null);
        assertEquals(0, reference.transformPositiveY(new Vector3d()).distance(0, -1, 0), 1e-7);
        assertEquals(0, reference.transform(new Vector3d(0, 0, -1)).distance(0, 0, 1), 1e-7);
        damage.set(1);
        assertFalse(ShipControlReference.isCandidate(design, damage, 1));
    }

    private static ShipFlightState flight(ShipDesign.Node node) {
        return new ShipFlightState(new ShipDesign(List.of(node), List.of(), 1), ShipPropellantData.EMPTY, new BitSet(), 0);
    }

    private static ShipDesign.Node hullNode(Block block) {
        return ShipDesign.Node.hull(HullRegion.capture(block(block), BlockPos.ZERO), BlockPos.ZERO);
    }

    private static Map<BlockPos, BlockState> block(Block block) {
        return Map.of(BlockPos.ZERO, block.defaultBlockState());
    }

    private static Map<ResourceKey<Block>, BlockPartProperties> properties(double coreWatts) {
        return Map.of(Blocks.IRON_BLOCK.builtInRegistryHolder().key(), properties(500, coreWatts),
                Blocks.COPPER_BLOCK.builtInRegistryHolder().key(), properties(0, 15),
                Blocks.OAK_STAIRS.builtInRegistryHolder().key(), properties(0, 30),
                Blocks.STONE.builtInRegistryHolder().key(), properties(0, 80));
    }

    private static BlockPartProperties properties(double torque, double watts) {
        return new BlockPartProperties(10, Map.of(), 0, 0, 0, 1, 800, 0, 0, 7, torque, watts);
    }
}
