package io.github.jxt159753.blockspaceprogram.assembly;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.CaptureLimits;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Craft;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortKey;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDockingState.Identity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDockingState.StageBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.Mode;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.IrisHatch;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class ShipDockingTest {
    private static final String SAVED_DOCKING = "blockspaceprogram:docking";
    private static BlockState dockingMarker;
    private static BlockState bearing;

    @BeforeClass
    public static void bootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        if (dockingMarker == null) {
            var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
            blocks.unfreeze();
            try {
                dockingMarker = Registry.register(blocks, "bsp_test:docking_ring",
                        new DockingInterfaceBlock(BlockBehaviour.Properties.of())).defaultBlockState();
                bearing = Registry.register(blocks, "bsp_test:docking_bearing",
                        new JointBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            } finally {
                blocks.freeze();
            }
        }
        var values = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(values);
        // FML seals the loaded config interface. Supply its in-memory record without starting a game server.
        var loadedConfig = ILoadedConfig.class.getPermittedSubclasses()[0]
                .getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
        loadedConfig.setAccessible(true);
        ShipServerConfig.SPEC.acceptConfig(ILoadedConfig.class.cast(loadedConfig.newInstance(values, null, null)));
    }

    @AfterClass
    public static void unloadConfig() {
        ShipServerConfig.SPEC.acceptConfig(null);
    }

    @Test
    public void hullRingRotatesWithItsLinkAndRetainsThePassageAfterSerialization() {
        var primary = ringShip(Direction.EAST, 4);
        var incoming = ringShip(Direction.NORTH, 4);
        var first = ShipDocking.openPorts(primary, new BitSet(), Set.of()).getFirst();
        var second = ShipDocking.openPorts(incoming, new BitSet(), Set.of()).getFirst();
        assertEquals(new Vec3(1, 2, 2), first.center());
        assertTrue(ShipDocking.openPorts(primary, bits(0), Set.of()).isEmpty());
        assertTrue(ShipDocking.openPorts(primary, new BitSet(), Set.of(first.key())).isEmpty());

        var rotation = PartPose.align(Direction.UP, Direction.NORTH, Direction.UP, Direction.WEST);
        var frame = ShipDocking.capture(first, second, new Quaterniond(PartPose.orientation(rotation)).normalize(),
                Vec3.ZERO, Vec3.ZERO, new CaptureLimits(0.25, 0.5, 8), true);
        assertNotNull(frame);
        var merged = ShipDocking.merge(primary, incoming, frame, first, second);
        assertNotNull(merged);
        assertTrue(merged.isValidLayout());
        assertTrue(ShipDocking.openPorts(merged, new BitSet(), Set.of()).isEmpty());
        var saved = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, merged).getOrThrow();
        var loaded = ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(merged, loaded);
        var rotated = loaded.nodes().getLast();
        var ring = rotated.hull().summary().dockingPorts().getFirst();
        assertTrue(ring.hollow());
        assertEquals(Direction.WEST, ring.normal());
        assertEquals(rotation.rotate(second.tangent()), ring.tangent());
        assertEquals(first.center(), rotated.point(ring.center()));
        assertEquals(ring.center(), loaded.links().getFirst().second().anchor());

        for (var node : loaded.nodes()) {
            int x = node == rotated ? 1 : 0;
            assertTrue(node.hull().contains(new BlockPos(x, 0, 0).subtract(node.hullOrigin())));
            for (int y = 1; y <= 2; y++) {
                for (int z = 1; z <= 2; z++) {
                    assertFalse(node.hull().contains(new BlockPos(x, y, z).subtract(node.hullOrigin())));
                }
            }
        }
        assertEquals(2, ShipDocking.openPorts(loaded.withoutLinks(Set.of(0)), new BitSet(), Set.of()).size());
    }

    @Test
    public void hullRingsAndTemplatePortsMatchByEdgeLength() {
        var ring = ringShip(Direction.EAST, 3);
        var box = PartFixtures.box(new BlockPos(1, 3, 3));
        var connector = new PartConnector(PartConnector.Kind.DOCKING, new Vec3(0, 1.5, 1.5), Direction.WEST, 3, 3);
        var part = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), box.types(), List.of(connector),
                List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var template = new ShipDesign(List.of(new ShipDesign.Node(part, PartPose.ROOT, -1)), List.of(), 1);
        var first = ShipDocking.openPorts(ring, new BitSet(), Set.of()).getFirst();
        var second = ShipDocking.openPorts(template, new BitSet(), Set.of()).getFirst();
        var limits = new CaptureLimits(0.25, 0.5, 8);
        var frame = ShipDocking.capture(second, first, new Quaterniond(), Vec3.ZERO, Vec3.ZERO, limits, true);
        assertNotNull(frame);
        var merged = ShipDocking.merge(template, ring, frame, second, first);
        assertNotNull(merged);
        assertTrue(merged.isValidLayout());
        var larger = ShipDocking.openPorts(ringShip(Direction.EAST, 4), new BitSet(), Set.of()).getFirst();
        assertNull(ShipDocking.capture(second, larger, new Quaterniond(), Vec3.ZERO, Vec3.ZERO, limits, true));
    }

    @Test
    public void sameShipClosureSkipsUnchangedPortsAndRetriesAfterDamageOrReleaseChanges() {
        var design = stationWithJoint();
        var closure = new ShipDocking.Closure();
        var open = List.copyOf(ShipDocking.openPorts(design, new BitSet(), Set.of()));
        var key = open.stream().filter(port -> port.normal() == Direction.WEST).findFirst().orElseThrow().key();
        var released = ShipDocking.openPorts(design, new BitSet(), Set.of(key));
        var observed = new AbstractList<Port>() {
            int reads;

            @Override public int size() { return released.size(); }
            @Override public Port get(int index) {
                reads++;
                return released.get(index);
            }
        };
        assertSame(design, closure.close(design, observed, 1, RegistryAccess.EMPTY));
        int reads = observed.reads;
        assertTrue(reads > 0);
        assertSame(design, closure.close(design, observed, 1, RegistryAccess.EMPTY));
        assertEquals(reads, observed.reads);

        var edited = JointControl.settings(design, 1, 90, 20, 1, 0);
        assertNotSame(design, edited);
        assertSame(edited, closure.close(edited, observed, 1, RegistryAccess.EMPTY));
        assertTrue(observed.reads > reads);

        var closed = closure.close(edited, open, 1, RegistryAccess.EMPTY);
        assertEquals(edited.links().size() + 1, closed.links().size());
        assertEquals(ShipDocking.closeAlignedPorts(edited, new BitSet(), Set.of()), closed);
        var reopened = closed.withoutLinks(Set.of(closed.links().size() - 1));
        var damaged = List.copyOf(ShipDocking.openPorts(reopened, bits(key.node()), Set.of()));
        assertSame(reopened, closure.close(reopened, damaged, 1, RegistryAccess.EMPTY));
        assertEquals(closed, closure.close(reopened, open, 1, RegistryAccess.EMPTY));
    }

    @Test
    public void sameShipClosureRetriesRejectedLinksWhenTheJointLimitIncreases() {
        var design = stationWithJoint();
        var ports = List.copyOf(ShipDocking.openPorts(design, new BitSet(), Set.of()));
        var closure = new ShipDocking.Closure();
        assertSame(design, closure.close(design, ports, 0, RegistryAccess.EMPTY));
        assertSame(design, closure.close(design, ports, 0, RegistryAccess.EMPTY));
        var closed = closure.close(design, ports, 1, RegistryAccess.EMPTY);
        assertTrue(closed.isValidLayout());
        assertEquals(design.links().size() + 1, closed.links().size());
        assertEquals(1, ShipJoints.connections(closed).size());
    }

    // Two modules joined at one ring, with a second aligned pair and an independent moving segment.
    private static ShipDesign stationWithJoint() {
        var east = dockingMarker.setValue(BlockStateProperties.FACING, Direction.EAST);
        var west = dockingMarker.setValue(BlockStateProperties.FACING, Direction.WEST);
        var stone = Blocks.STONE.defaultBlockState();
        var first = HullAssembly.build(Map.of(BlockPos.ZERO, east, BlockPos.ZERO.south(), stone,
                        BlockPos.ZERO.south(2), east, BlockPos.ZERO.south(3), bearing,
                        BlockPos.ZERO.south(3).above(), stone, BlockPos.ZERO.north(),
                        dockingMarker.setValue(BlockStateProperties.FACING, Direction.UP)),
                BlockPos.ZERO, Vec3.atCenterOf(BlockPos.ZERO), HullAssembly.AttachedParts.EMPTY,
                Map.of(), 384, ShipDesign.MAX_HULL_NODES, false, false, (marker, shell, cells, blocked) -> {}).design();
        var other = HullRegion.capture(Map.of(BlockPos.ZERO, west, BlockPos.ZERO.south(), stone,
                BlockPos.ZERO.south(2), west), BlockPos.ZERO);
        var second = new ShipDesign(List.of(ShipDesign.Node.hull(other, BlockPos.ZERO)), List.of(), 1);
        var a = ShipDocking.openPorts(first, new BitSet(), Set.of()).stream()
                .filter(port -> port.normal() == Direction.EAST && port.center().z == 0.5).findFirst().orElseThrow();
        var b = ShipDocking.openPorts(second, new BitSet(), Set.of()).stream()
                .filter(port -> port.center().z == 0.5).findFirst().orElseThrow();
        var design = ShipDocking.merge(first, second, new PartPose(new BlockPos(4, 0, 0), OctahedralGroup.IDENTITY), a, b);
        assertTrue(design.isValidLayout());
        return design;
    }

    @Test
    public void mapsControlReferenceThroughDockingAndAReorderedSplit() {
        int pilot = ShipControlReference.PILOT_SEAT;
        int reference = ShipControlReference.merge(pilot, 2, 70);
        assertEquals(72, reference);
        assertEquals(5, ShipControlReference.merge(5, 2, 70));
        assertEquals(pilot, ShipControlReference.merge(pilot, pilot, 70));

        var retained = ShipDesign.indices(74, List.of(73, 70, 71, 72));
        var detached = ShipDesign.indices(74, List.of(2, 0, 1));
        assertEquals(3, ShipControlReference.remap(reference, retained));
        assertEquals(pilot, ShipControlReference.remap(reference, detached));
        assertEquals(pilot, ShipControlReference.remap(pilot, retained));
    }

    @Test
    public void capturesOnlyMatchingPortsWithinDistanceSpeedAndAngleLimits() {
        Port a = port(new Vec3(2, 1, 1), Direction.EAST, 8);
        Port b = port(new Vec3(0, 1, 1), Direction.WEST, 8);
        var limits = new CaptureLimits(0.25, 0.5, 8);
        var alignment = ShipDocking.capture(a, b, new Quaterniond().rotateX(Math.toRadians(92)),
                new Vec3(0.1, 0, 0), new Vec3(-0.3, 0, 0), limits);
        assertNotNull(alignment);
        assertEquals(0, alignment.point(b.center()).distanceToSqr(a.center()), 0);
        assertEquals(Direction.SOUTH, alignment.rotation().rotate(Direction.UP));
        assertEquals(new BlockPos(8, 8, 0), alignment.origin());

        assertNull(ShipDocking.capture(a, port(b.center(), Direction.WEST, 16), new Quaterniond(),
                Vec3.ZERO, Vec3.ZERO, limits));
        assertNull(ShipDocking.capture(a, b, new Quaterniond(), new Vec3(0.26, 0, 0), Vec3.ZERO, limits));
        assertNull(ShipDocking.capture(a, b, new Quaterniond(), Vec3.ZERO, new Vec3(0.51, 0, 0), limits));
        assertNull(ShipDocking.capture(a, b, new Quaterniond().rotateX(Math.toRadians(12)),
                Vec3.ZERO, Vec3.ZERO, limits));
        assertNull(ShipDocking.capture(a, b, new Quaterniond().rotateZ(Math.toRadians(12)),
                Vec3.ZERO, Vec3.ZERO, limits));
    }

    @Test
    public void softCaptureUsesThePortCenterLimitsAndCanBeDisabled() {
        var first = port(new Vec3(2, 1, 1), Direction.EAST, 8);
        var second = port(new Vec3(0, 1, 1), Direction.WEST, 8);
        var hard = new CaptureLimits(0.25, 0.5, 8);
        var soft = hard.softCapture(1, 1, 15);
        var offset = new Vec3(0.90, -0.25, -0.31);
        var speed = new Vec3(-0.90, 0.12, 0.18);
        var rotation = new Quaterniond().rotateZ(Math.toRadians(14.5));
        assertEquals(new CaptureLimits(1, 1, 15), soft);
        assertNull(hard.softCapture(0, 1, 15));
        assertEquals(hard, hard.softCapture(0.1, 0.2, 0));
        assertNull(ShipDocking.capture(first, second, rotation, offset, speed, hard, false));
        assertNotNull(ShipDocking.capture(first, second, rotation, offset, speed, soft, false));
        assertNull(ShipDocking.capture(first, second, rotation, offset.add(0.1, 0, 0), speed, soft, false));
        assertNull(ShipDocking.capture(first, second, rotation, offset, speed.scale(1.1), soft, false));
        assertNull(ShipDocking.capture(first, second, new Quaterniond().rotateZ(Math.toRadians(15.1)), offset, speed,
                soft, false));
        assertNull(ShipDocking.capture(first, port(second.center(), Direction.WEST, 12), rotation, offset, speed, soft, false));
    }

    @Test
    public void softCaptureTargetsTheNearestQuarterTurnAllowedByTheHull() {
        var first = port(new Vec3(2, 1, 1), Direction.EAST, 8);
        var second = port(new Vec3(1, 1, 0), Direction.NORTH, 8);
        var yaw = new Quaterniond().rotateY(Math.PI / 2);
        var soft = new CaptureLimits(1, 1, 15);
        var offset = new Vec3(0.7, 0, 0);
        var rotation = new Quaterniond(yaw).rotateY(Math.toRadians(12));
        var frame = ShipDocking.capture(first, second, rotation, offset, Vec3.ZERO, soft, true);
        assertNotNull(frame);
        assertEquals(0, DockingGeometry.angleDegrees(yaw, new Quaterniond(PartPose.orientation(frame.rotation())).normalize()),
                1e-6);
        assertEquals(first.center(), frame.point(second.center()));
        var roll = new Quaterniond().rotateX(Math.PI / 2).mul(yaw);
        assertNotNull(ShipDocking.capture(first, second, roll, offset, Vec3.ZERO, soft, false));
        assertNull(ShipDocking.capture(first, second, roll, offset, Vec3.ZERO, soft, true));
        var shifted = port(second.center().add(0, 0.25, 0), second.normal(), second.size());
        assertNull(ShipDocking.capture(first, shifted, yaw, offset, Vec3.ZERO, soft, true));
    }

    @Test
    public void dockingFrameRoundTripsQuarterGridAndPartOrientation() {
        PartPose frame = ShipDocking.capture(port(new Vec3(2, 1, 1), Direction.EAST, 8),
                port(new Vec3(0, 1, 1), Direction.WEST, 8), new Quaterniond().rotateX(Math.PI / 2),
                Vec3.ZERO, Vec3.ZERO, new CaptureLimits(0.25, 0.5, 8));
        var part = new PartPose(new BlockPos(-11, 17, 23), OctahedralGroup.IDENTITY);
        assertNotNull(frame);
        assertEquals(part, part.in(frame).relativeTo(frame));
        assertEquals(PartPose.ROOT, frame.relativeTo(frame));
    }

    @Test
    public void choosesTheInterceptedPortRatherThanTheNearestPort() {
        var ports = IntStream.range(0, 5).mapToObj(index -> new Port(
                new Endpoint(0, index, Direction.EAST, Vec3.ZERO), new Vec3(0, 0, 2 * index),
                Direction.EAST, Direction.UP, 4)).toList();
        var station = craft(false, false, Vec3.ZERO, new Quaterniond(), Vec3.ZERO, ports);
        var ownPort = port(Vec3.ZERO, Direction.WEST, 4);
        for (int index : new int[] {1, 3}) {
            var visitor = craft(true, false, new Vec3(35, 0, 4), new Quaterniond(),
                    new Vec3(-5, 0, (2 * index - 4) / 7.0), List.of(ownPort));
            var result = ShipDocking.approach(visitor, station, WorldWrapping.XAxis.NONE, null);

            assertNotNull(result);
            assertEquals(ports.get(index).key(), result.pair().target());
            assertEquals(35, result.reading().axial(), 1e-10);
            assertEquals(5, result.reading().closing(), 1e-10);
        }
    }

    @Test
    public void fittedRelativeVelocityPreservesBothPortsTangentialMotion() {
        var ownPort = port(new Vec3(0, 1, 0), Direction.WEST, 4);
        var targetPort = port(new Vec3(0, 2, 0), Direction.EAST, 4);
        var ownCenter = new Vec3(10, 0, 0);
        var own = new Craft(UUID.randomUUID(), true, 100, false, ownCenter, ownCenter,
                new Vec3(-4, 0, 0), new Vec3(0, 0, 0.25), new Quaterniond(), List.of(ownPort));
        var target = new Craft(UUID.randomUUID(), false, 100, false, Vec3.ZERO, Vec3.ZERO,
                new Vec3(2, 0, 0), new Vec3(0, 0, -0.25), new Quaterniond(), List.of(targetPort));

        var result = ShipDocking.approach(own, target, new Vec3(-0.25, 0.5, 0), WorldWrapping.XAxis.NONE, null);

        assertNotNull(result);
        assertEquals(1, result.reading().closing(), 1e-10);
        assertEquals(Math.hypot(1, 0.5), result.reading().speed(), 1e-10);
    }

    @Test
    public void onlyOffersFreeMatchingPortsAndBreaksMissTiesByAngle() {
        var position = new Vec3(0, 1, 0);
        var wrongSize = new Port(new Endpoint(0, 0, Direction.EAST, position), position, Direction.EAST, Direction.UP, 8);
        var wrongAngle = new Port(new Endpoint(0, 1, Direction.DOWN, position), position, Direction.DOWN, Direction.WEST, 4);
        var aligned = new Port(new Endpoint(0, 2, Direction.EAST, position), position, Direction.EAST, Direction.UP, 4);
        var ownPort = port(position, Direction.WEST, 4);
        var visitor = craft(true, false, Vec3.ZERO, new Quaterniond(), Vec3.ZERO, List.of(ownPort));
        var station = craft(false, false, Vec3.ZERO, new Quaterniond(), Vec3.ZERO, List.of(wrongSize, wrongAngle, aligned));
        var result = ShipDocking.approach(visitor, station, WorldWrapping.XAxis.NONE, null);

        assertNotNull(result);
        assertEquals(aligned.key(), result.pair().target());
        assertNull(ShipDocking.approach(visitor, station, WorldWrapping.XAxis.NONE,
                new PortPair(ownPort.key(), wrongSize.key())));
        assertNull(ShipDocking.approach(visitor, station, WorldWrapping.XAxis.NONE,
                new PortPair(ownPort.key(), new PortKey(0, 3))));

    }

    @Test
    public void hullAlignmentChoosesAnUprightFrameEvenWhenRollWouldBeCloser() {
        var ownPort = port(new Vec3(2, 1, 1), Direction.EAST, 4);
        var peerPort = port(new Vec3(0, 1, 1), Direction.WEST, 4);
        var visitor = craft(true, true, Vec3.ZERO, new Quaterniond(), Vec3.ZERO, List.of(ownPort));
        var roll = new Quaterniond().rotateX(Math.toRadians(88));
        var station = craft(false, true, new Vec3(4, 0, 0), roll, Vec3.ZERO, List.of(peerPort));
        var bakedStation = craft(false, false, station.center(), roll, Vec3.ZERO, List.of(peerPort));

        var hullAlignment = ShipDocking.approach(visitor, station, WorldWrapping.XAxis.NONE, null);
        var bakedAlignment = ShipDocking.approach(visitor, bakedStation, WorldWrapping.XAxis.NONE, null);
        assertNotNull(hullAlignment);
        assertNotNull(bakedAlignment);
        assertEquals(hullAlignment.toString(), 88, hullAlignment.reading().angleDegrees(), 1e-5);
        assertEquals(0, DockingGeometry.angleDegrees(roll, hullAlignment.ownHeading()), 1e-5);
        assertEquals(2, bakedAlignment.reading().angleDegrees(), 1e-5);
    }

    private static Craft craft(boolean piloted, boolean hull, Vec3 position, Quaterniond orientation, Vec3 velocity,
            List<Port> ports) {
        return new Craft(UUID.randomUUID(), piloted, 100, hull, position, position, velocity, Vec3.ZERO, orientation, ports);
    }

    @Test
    public void mergesHullBlocksAndAttachmentsOnTheBlockGrid() {
        var primary = hullShip(Direction.EAST);
        var first = port(primary);
        for (var yaw : Rotation.values()) {
            var axes = PartPose.align(Direction.UP, Direction.NORTH, Direction.UP, yaw.rotate(Direction.NORTH));
            var yawFrame = new PartPose(BlockPos.ZERO, axes);
            var incoming = hullShip(yawFrame.localDirection(Direction.WEST));
            var second = port(incoming);
            var frame = ShipDocking.capture(first, second, new Quaterniond(PartPose.orientation(axes)).normalize(),
                    Vec3.ZERO, Vec3.ZERO, new CaptureLimits(0.25, 0.5, 8));
            assertNotNull(frame);
            var merged = ShipDocking.merge(primary, incoming, frame, first, second);
            assertNotNull(merged);
            assertTrue(merged.isValidLayout());
            assertEquals(2, merged.partCount());
            assertEquals(4, merged.nodes().size());
            var source = incoming.nodes().getLast();
            var target = merged.nodes().getLast();
            assertEquals(source.hull().mass(), target.hull().mass(), 0);
            assertEquals(1, target.hull().size());
            var cell = BlockPos.containing(frame.point(Vec3.atCenterOf(source.hullOrigin())));
            target.hull().forEach((pos, material) -> {
                assertEquals(cell, target.hullOrigin().offset(pos));
                assertEquals(yaw.rotate(Direction.NORTH), material.state().getValue(BlockStateProperties.HORIZONTAL_FACING));
            });
            assertEquals(List.of(List.of(0, 1), List.of(2, 3)), merged.components(Set.of(merged.links().size() - 1)));
            var saved = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, merged).getOrThrow();
            assertEquals(merged, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
        }
    }

    @Test
    public void rejectsIncomingHullOutsideTheUprightBlockGrid() {
        var primary = hullShip(Direction.EAST);
        var incoming = hullShip(Direction.WEST);
        var first = port(primary);
        var second = port(incoming);
        var limits = new CaptureLimits(0.25, 0.5, 8);
        var roll = ShipDocking.capture(first, second, new Quaterniond().rotateX(Math.PI / 2),
                Vec3.ZERO, Vec3.ZERO, limits);
        assertNotNull(roll);
        assertNull(ShipDocking.merge(primary, incoming, roll, first, second));

        var shifted = new Port(second.endpoint(), second.center().add(0, 0.25, 0), second.normal(),
                second.tangent(), second.size());
        var fractional = ShipDocking.capture(first, shifted, new Quaterniond(), Vec3.ZERO, Vec3.ZERO, limits);
        assertNotNull(fractional);
        assertNull(ShipDocking.merge(primary, incoming, fractional, first, shifted));
    }

    @Test
    public void releaseRestoresOriginalStageOrderAndIdentity() {
        var first = new Identity(UUID.randomUUID(), Optional.empty(), Optional.empty());
        var second = new Identity(UUID.randomUUID(), Optional.of(UUID.randomUUID()), Optional.empty());
        var a = new ShipDockingState(List.of(new StageBlock(bits(0, 1), 0, 2, 0, Optional.of(first))), Set.of());
        var b = new ShipDockingState(List.of(new StageBlock(bits(0, 1), 0, 3, 1, Optional.of(second))), Set.of());
        var merged = a.merge(b, 2).release(new PortKey(2, 0));
        assertEquals(3, merged.nextStage(1));
        assertEquals(second, merged.rootIn(List.of(3, 2)).identity().orElseThrow());
        var incoming = merged.project(new int[]{-1, -1, 0, 1}, 0, 5);
        assertEquals(3, incoming.stageCount());
        assertEquals(1, incoming.stage());
        assertEquals(0, incoming.mapStage(2));
        assertEquals(2, incoming.mapStage(4));
        assertEquals(Set.of(new PortKey(0, 0)), incoming.state().released());
        assertEquals(2, merged.project(new int[]{-1, -1, 0, 1}, 4, 5).stage());
    }

    @Test
    public void stageMembershipSurvivesDockingSaveAndReorderedProjection() {
        var first = new Identity(UUID.randomUUID(), Optional.empty(), Optional.empty());
        var second = new Identity(UUID.randomUUID(), Optional.empty(), Optional.empty());
        var a = ShipDockingState.EMPTY.snapshot(chain(70, 2), 0, first);
        var b = ShipDockingState.EMPTY.snapshot(chain(70, 3), 1, second);
        var merged = a.merge(b, 70).release(new PortKey(139, 0));
        var codec = ShipDockingState.Serialization.CODEC;
        var restored = codec.parse(NbtOps.INSTANCE, codec.encodeStart(NbtOps.INSTANCE, merged).getOrThrow()).getOrThrow();
        assertEquals(merged, restored);
        assertEquals(70, restored.stages().getFirst().parts().cardinality());
        assertEquals(70, restored.stages().getLast().parts().cardinality());
        assertEquals(0, restored.actionStage(64, -1));
        assertEquals(3, restored.actionStage(139, -1));

        var indices = ShipDesign.indices(140, List.of(70, 139, 0, 64, 69));
        var fragment = restored.project(indices, 1, 5);
        assertEquals(bits(2, 3, 4), fragment.state().stages().getFirst().parts());
        assertEquals(bits(0, 1), fragment.state().stages().getLast().parts());
        assertEquals(0, fragment.state().stages().getLast().root());
        assertEquals(second, fragment.state().rootIn(List.of(0, 1)).identity().orElseThrow());

        var incoming = restored.project(ShipDesign.indices(140, IntStream.range(70, 140).boxed().toList()), 1, 5);
        assertEquals(3, incoming.stageCount());
        assertEquals(1, incoming.stage());
        assertEquals(Set.of(new PortKey(69, 0)), incoming.state().released());
    }

    @Test
    public void savedDockingStateRoundTripsAndRemapsInBothLoaders() {
        var first = new Identity(UUID.randomUUID(), Optional.empty(), Optional.of(Component.literal("Primary")));
        var pad = GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new BlockPos(-71, 62, 93));
        var second = new Identity(UUID.randomUUID(), Optional.of(UUID.randomUUID()), Optional.empty(), Optional.of(pad));
        var state = new ShipDockingState(List.of(
                new StageBlock(bits(0, 1), 1, 2, 0, Optional.of(first)),
                new StageBlock(bits(2), 2, 3, 1, Optional.of(second))), Set.of(new PortKey(1, 3), new PortKey(2, 4)));
        var persistentData = saveDockingState(state);
        var snapshot = shipSnapshot(persistentData);

        assertEquals(state, AssembledShipEntity.readEntityDockingState(RegistryAccess.EMPTY, persistentData, null, first.id()));
        assertEquals(state, AssembledShipEntity.readSavedDockingState(RegistryAccess.EMPTY, snapshot, null));
        assertEquals(Optional.of(pad), state.originalShip(2).orElseThrow().launchPad());
        assertTrue(state.originalShip(0).orElseThrow().launchPad().isEmpty());
        var carried = state.withoutLaunchPads();
        assertEquals(second.id(), carried.originalShip(2).orElseThrow().id());
        assertTrue(carried.originalShip(2).orElseThrow().launchPad().isEmpty());

        var source = new ShipDesign.SourceNodes(3, List.of(2, 0));
        var remapped = new ShipDockingState(List.of(
                new StageBlock(bits(1), -1, 2, 0, Optional.empty()),
                new StageBlock(bits(0), 0, 3, 1, Optional.of(second))), Set.of(new PortKey(0, 4)));
        assertEquals(remapped, AssembledShipEntity.readEntityDockingState(RegistryAccess.EMPTY, persistentData, source, first.id()));
        assertEquals(remapped, AssembledShipEntity.readSavedDockingState(RegistryAccess.EMPTY, snapshot, source));
    }

    @Test
    public void partialDockingRecordIsDiscardedInBothLoaders() {
        var state = new ShipDockingState(List.of(new StageBlock(bits(0), 0, 1, 0, Optional.empty())), Set.of());
        var persistentData = saveDockingState(state);
        var saved = persistentData.getCompound(SAVED_DOCKING);
        var origins = saved.getList("origins", Tag.TAG_COMPOUND);
        var invalidOrigin = origins.getCompound(0).copy();
        invalidOrigin.putInt("count", 0);
        origins.add(invalidOrigin);
        var snapshot = shipSnapshot(persistentData);

        var ops = RegistryAccess.EMPTY.createSerializationContext(NbtOps.INSTANCE);
        var result = ShipDockingState.Serialization.CODEC.parse(ops, saved);
        assertTrue(result.error().isPresent());
        assertEquals(state, result.resultOrPartial().orElseThrow());

        var source = new ShipDesign.SourceNodes(2, List.of(0));
        assertSame(ShipDockingState.EMPTY,
                AssembledShipEntity.readEntityDockingState(RegistryAccess.EMPTY, persistentData, source, UUID.randomUUID()));
        assertSame(ShipDockingState.EMPTY, AssembledShipEntity.readSavedDockingState(RegistryAccess.EMPTY, snapshot, source));
        assertFalse(persistentData.contains(SAVED_DOCKING));
        assertEquals(saved, snapshot.getCompound("NeoForgeData").get(SAVED_DOCKING));
    }

    @Test
    public void damageFollowsHighNodeIndicesThroughDockingAndSeparation() {
        var a = new ShipFlightState(chain(65, 1), ShipPropellantData.EMPTY, bits(1, 63, 64, 200), 0);
        var b = new ShipFlightState(chain(67, 1), ShipPropellantData.EMPTY, bits(0, 64, 65), 0);
        var layout = chain(132, 2);
        var merged = a.docked(layout, b, a.dockedDamage(b), ShipDockingState.EMPTY);
        assertEquals(bits(1, 63, 64, 65, 129, 130), merged.damagedParts());
        assertFalse(merged.isDamaged(2));

        var members = IntStream.iterate(131, node -> node >= 63, node -> node - 1).boxed().toList();
        var fragment = layout.subset(members, Set.of(), new BlockPos(131, 0, 0));
        var separated = merged.fragment(fragment, members, ShipDesign.indices(132, members), 0, ShipDockingState.EMPTY);
        assertEquals(bits(1, 2, 66, 67, 68), separated.damagedParts());

        var saved = new CompoundTag();
        saved.putLongArray("DamagedParts", merged.damagedParts().toLongArray());
        assertEquals(merged.damagedParts(), AssembledShipEntity.readDamagedParts(saved));
        saved.putLong("DamagedParts", -1);
        assertTrue(AssembledShipEntity.readDamagedParts(saved).isEmpty());
    }

    @Test
    public void burnedHullRemainsDamagedAfterRebuildingAndSeparating() {
        var parts = chain(65, 1);
        var origin = new BlockPos(0, -1, 0);
        var hullBlocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < parts.nodes().size(); x++) {
            hullBlocks.put(origin.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
        }
        var hull = HullRegion.capture(hullBlocks, origin);
        var nodes = new ArrayList<>(parts.nodes());
        nodes.add(ShipDesign.Node.hull(hull, origin));
        var links = new ArrayList<>(parts.links());
        links.add(new ShipDesign.Link(new Endpoint(65, -1, Direction.UP, new Vec3(64.5, 1, 0.5)),
                new Endpoint(64, -1, Direction.DOWN, new Vec3(0.5, 0, 0.5)), true, false, -1));
        var layout = new ShipDesign(nodes, links, 1);
        var state = new ShipFlightState(layout, ShipPropellantData.EMPTY, new BitSet(), 0);
        state.updateHeating(new Vector3d(0, -1, 0), 1, 960, 2, 0.025);
        assertEquals(List.of(new ShipFlightState.DamagedNode(65, 0, null, 0)), state.applyDamage());
        assertEquals(bits(65), state.damagedParts());
        assertEquals(bits(65), state.withGraph(layout, 0, ShipDockingState.EMPTY).damagedParts());

        var members = List.of(64, 65);
        var fragment = layout.subset(members, Set.of(), new BlockPos(64, 0, 0));
        var fragmentState = state.fragment(fragment, members, ShipDesign.indices(nodes.size(), members), 0, ShipDockingState.EMPTY);
        assertEquals(bits(1), fragmentState.damagedParts());
    }

    @Test
    public void flightCodecsAcceptMergedLimitsWhileBlueprintsKeepAssemblyLimits() {
        var layout = chain(ShipDesign.MAX_MERGED_PARTS, ShipDesign.MAX_MERGED_STAGES);
        assertTrue(layout.isValidLayout());
        assertFalse(layout.isValid());
        var tag = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, layout).getOrThrow();
        assertEquals(layout, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow());
        assertTrue(ShipDesign.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ShipDesign.FLIGHT_STREAM_CODEC.encode(buffer, layout);
            assertEquals(layout.flightLayoutBytes(RegistryAccess.EMPTY), buffer.readableBytes());
            var synced = ShipDesign.FLIGHT_STREAM_CODEC.decode(buffer);
            assertEquals(layout.stageCount(), synced.stageCount());
            assertEquals(layout.links(), synced.links());
            assertEquals(layout.nodes().stream().map(ShipDesign.Node::pose).toList(),
                    synced.nodes().stream().map(ShipDesign.Node::pose).toList());
            assertEquals(0, buffer.readableBytes());
            assertThrows(EncoderException.class, () -> ShipDesign.BLUEPRINT_STREAM_CODEC.encode(buffer, layout));

            buffer.clear();
            var pose = new PartPose(new BlockPos(-345, 4_096, 7_250), OctahedralGroup.IDENTITY);
            PartPose.STREAM_CODEC.encode(buffer, pose);
            assertEquals(pose, PartPose.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    private static BitSet bits(int... indices) {
        var bits = new BitSet();
        for (int index : indices) {
            bits.set(index);
        }
        return bits;
    }

    private static CompoundTag saveDockingState(ShipDockingState state) {
        var ops = RegistryAccess.EMPTY.createSerializationContext(NbtOps.INSTANCE);
        var persistentData = new CompoundTag();
        persistentData.put(SAVED_DOCKING, ShipDockingState.Serialization.CODEC.encodeStart(ops, state).getOrThrow());
        return persistentData;
    }

    private static CompoundTag shipSnapshot(CompoundTag persistentData) {
        var snapshot = new CompoundTag();
        snapshot.put("NeoForgeData", persistentData.copy());
        return snapshot;
    }

    private static ShipDesign chain(int count, int stages) {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        var pod = new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.COMMAND_POD), List.of(), List.of(), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
        var nodes = new ArrayList<ShipDesign.Node>();
        var links = new ArrayList<ShipDesign.Link>();
        for (int index = 0; index < count; index++) {
            var pose = new PartPose(new BlockPos(index * 4, 0, 0), OctahedralGroup.IDENTITY);
            nodes.add(new ShipDesign.Node(index == 0 ? pod : sample, pose, -1));
            if (index > 0) {
                var first = new Endpoint(index - 1, -1, Direction.EAST, new Vec3(1, 0.5, 0.5));
                var second = new Endpoint(index, -1, Direction.WEST, new Vec3(0, 0.5, 0.5));
                links.add(new ShipDesign.Link(first, second, true, false, -1));
            }
        }
        return new ShipDesign(nodes, links, stages);
    }

    private static Port port(Vec3 center, Direction normal, int size) {
        return new Port(new Endpoint(0, 0, normal, center), center, normal, Direction.UP, size);
    }

    private static Port port(ShipDesign design) {
        var connector = design.nodes().getFirst().part().connectors().getFirst();
        return port(connector.center(), connector.normal(), connector.sizeQuarters());
    }

    @Test
    public void profilesOnlyChangeTheSurfaceAndFitAllPortSizesAndFacings() {
        var block = (DockingInterfaceBlock) dockingMarker.getBlock();
        for (var facing : Direction.values()) {
            for (int size = 1; size <= 5; size++) {
                for (boolean hollow : new boolean[]{false, true}) {
                    if (hollow && size < 3) continue;
                    var input = new LinkedHashMap<BlockPos, BlockState>();
                    for (int i = 0; i < size; ++i) {
                        for (int j = 0; j < size; ++j) {
                            if (hollow && i > 0 && j > 0 && i < size - 1 && j < size - 1) continue;
                            var pos = switch (facing.getAxis()) {
                                case X -> new BlockPos(0, i, j);
                                case Y -> new BlockPos(i, 0, j);
                                case Z -> new BlockPos(i, j, 0);
                            };
                            input.put(pos, dockingMarker.setValue(BlockStateProperties.FACING, facing));
                        }
                    }
                    var ports = HullRegion.capture(input, BlockPos.ZERO).summary().dockingPorts();
                    assertEquals(1, ports.size());
                    assertEquals(hollow, ports.getFirst().hollow());
                    for (var shape : List.of(Shape.ROUNDED, Shape.SMOOTH, Shape.SQUARE)) {
                        var origin = input.get(BlockPos.ZERO);
                        var selection = block.collect(pos -> input.getOrDefault(pos, Blocks.AIR.defaultBlockState()),
                                BlockPos.ZERO, origin, ConnectedHullBlock.Scope.LAYER, 25);
                        assertEquals(input.keySet(), selection.blocks().keySet());
                        input.putAll(ConnectedHullBlock.shaped(selection.blocks(), origin));
                        var pieces = DockingInterfaceBlock.profiles(input);
                        assertEquals(shape == Shape.SMOOTH ? input.size() : 0, pieces.size());
                        if (shape == Shape.SMOOTH) {
                            assertEquals(new DockingInterfaceBlock.Piece(size, 1 - size, 1 - size, hollow),
                                    pieces.get(BlockPos.ZERO));
                        }
                        assertEquals(ports, HullRegion.capture(input, BlockPos.ZERO).summary().dockingPorts());
                    }
                }
            }
        }
    }

    @Test
    public void hatchesNeverAddMarkersOrChangeTheOuterRing() {
        for (var facing : Direction.values()) {
            for (int size = 3; size <= 5; size++) {
                var input = filledPort(facing, size);
                var target = BlockPos.ZERO.relative(IrisHatch.right(facing.getAxis()))
                        .relative(IrisHatch.up(facing.getAxis()));
                var center = DockingInterfaceBlock.switchFunction(input, target);
                assertEquals((size - 2) * (size - 2), center.size());
                assertTrue(center.values().stream().allMatch(DockingInterfaceBlock::isHatch));
                var rim = new LinkedHashMap<>(input);
                center.keySet().forEach(rim::remove);
                var reference = HullRegion.capture(rim, BlockPos.ZERO).summary().dockingPorts();
                assertTrue(reference.getFirst().hollow());
                input.putAll(center);
                for (var mode : List.of(Mode.CLOSED, Mode.OPEN)) {
                    center.keySet().forEach(cell -> input.put(cell, input.get(cell).setValue(DockingInterfaceBlock.MODE, mode)));
                    assertEquals(size - 2, IrisHatch.layout(input::get, target, input.get(target)).size());
                    for (var shape : List.of(Shape.ROUNDED, Shape.SMOOTH, Shape.SQUARE)) {
                        input.putAll(ConnectedHullBlock.shaped(input, input.get(target)));
                        assertEquals(shape, input.get(target).getValue(DockingInterfaceBlock.PROFILE));
                        assertEquals(mode, input.get(target).getValue(DockingInterfaceBlock.MODE));
                        assertEquals(reference, HullRegion.capture(input, BlockPos.ZERO).summary().dockingPorts());
                        var profiles = DockingInterfaceBlock.profiles(input);
                        assertEquals(shape == Shape.SMOOTH ? rim.keySet() : Set.of(), profiles.keySet());
                        assertTrue(profiles.values().stream().allMatch(DockingInterfaceBlock.Piece::hollow));
                    }
                }
                input.putAll(DockingInterfaceBlock.switchFunction(input, target));
                assertEquals(filledPort(facing, size), input);
            }
        }
    }

    @Test
    public void standaloneDoorCanUseTheWholeSquareWithoutCreatingAPort() {
        for (int size = 1; size <= 3; ++size) {
            var cells = filledPort(Direction.WEST, size);
            var hatch = DockingInterfaceBlock.switchFunction(cells, BlockPos.ZERO);
            assertEquals(cells.size(), hatch.size());
            var summary = HullRegion.capture(hatch, BlockPos.ZERO).summary();
            assertTrue(summary.dockingPorts().isEmpty());
            assertFalse(summary.types().contains(PartType.SEPARATOR));
            assertEquals(size, IrisHatch.layout(hatch::get, BlockPos.ZERO, hatch.get(BlockPos.ZERO)).size());
            assertEquals(cells, DockingInterfaceBlock.switchFunction(hatch, BlockPos.ZERO));
        }
    }

    @Test
    public void singleCellSwitchKeepsPaintFacingAndProfileAndGroupFinishesTheDoor() {
        var cells = filledPort(Direction.DOWN, 5);
        var target = new BlockPos(2, 0, 2);
        var port = cells.get(target).setValue(ConnectedHullBlock.COLOR, DyeColor.BLUE)
                .setValue(DockingInterfaceBlock.PROFILE, Shape.ROUNDED);
        var single = DockingInterfaceBlock.switchFunction(Map.of(target, port), target);
        assertEquals(Map.of(target, port.setValue(DockingInterfaceBlock.MODE, Mode.CLOSED)), single);
        cells.putAll(single);
        var rest = DockingInterfaceBlock.switchFunction(cells, target.east());
        assertEquals(8, rest.size());
        assertFalse(rest.containsKey(target));
        cells.putAll(rest);
        assertEquals(3, IrisHatch.layout(cells::get, target, cells.get(target)).size());
        assertEquals(port, DockingInterfaceBlock.switchFunction(cells, target).get(target));
    }

    @Test
    public void closedDoorsDockAndRetainIndependentStatesWhenSaved() {
        var primary = doorShip(Direction.EAST, Mode.CLOSED);
        var incoming = doorShip(Direction.NORTH, Mode.CLOSED);
        var first = ShipDocking.openPorts(primary, new BitSet(), Set.of()).getFirst();
        var second = ShipDocking.openPorts(incoming, new BitSet(), Set.of()).getFirst();
        var rotation = PartPose.align(Direction.UP, Direction.NORTH, Direction.UP, Direction.WEST);
        var frame = ShipDocking.capture(first, second, new Quaterniond(PartPose.orientation(rotation)).normalize(),
                Vec3.ZERO, Vec3.ZERO, new CaptureLimits(0.25, 0.5, 8), true);
        assertNotNull(frame);
        for (var mode : List.of(Mode.CLOSED, Mode.OPEN)) {
            var merged = ShipDocking.merge(primary, doorShip(Direction.NORTH, mode), frame, first, second);
            assertNotNull(merged);
            var saved = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, merged).getOrThrow();
            var loaded = ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(merged, loaded);
            var doors = new AssemblyHullEditor.Grid(loaded).blocks().values().stream()
                    .filter(DockingInterfaceBlock::isHatch).toList();
            assertEquals(8, doors.size());
            assertEquals(mode == Mode.OPEN ? 4 : 0, doors.stream()
                    .filter(state -> state.getValue(DockingInterfaceBlock.MODE) == Mode.OPEN).count());
            assertEquals(2, ShipDocking.openPorts(loaded.withoutLinks(Set.of(0)), new BitSet(), Set.of()).size());
        }
    }

    private static ShipDesign doorShip(Direction facing, Mode mode) {
        var cells = filledPort(facing, 4);
        var center = BlockPos.ZERO.relative(IrisHatch.right(facing.getAxis())).relative(IrisHatch.up(facing.getAxis()));
        DockingInterfaceBlock.switchFunction(cells, center).forEach((pos, state) ->
                cells.put(pos, state.setValue(DockingInterfaceBlock.MODE, mode)));
        var hull = HullRegion.capture(cells, BlockPos.ZERO);
        return new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
    }

    private static Map<BlockPos, BlockState> filledPort(Direction facing, int size) {
        var input = new LinkedHashMap<BlockPos, BlockState>();
        for (int i = 0; i < size; ++i) {
            for (int j = 0; j < size; ++j) {
                var pos = BlockPos.ZERO.relative(IrisHatch.right(facing.getAxis()), i)
                        .relative(IrisHatch.up(facing.getAxis()), j);
                input.put(pos, dockingMarker.setValue(BlockStateProperties.FACING, facing));
            }
        }
        return input;
    }

    @Test
    public void incompleteOrMixedProfilesHaveNoContinuousShell() {
        var smooth = dockingMarker.setValue(DockingInterfaceBlock.PROFILE, Shape.SMOOTH);
        var tiles = new LinkedHashMap<BlockPos, BlockState>();
        tiles.put(BlockPos.ZERO, smooth);
        tiles.put(BlockPos.ZERO.east(), smooth);
        tiles.put(BlockPos.ZERO.south(), smooth);
        assertTrue(DockingInterfaceBlock.profiles(tiles).isEmpty());
        tiles.put(BlockPos.ZERO.south().east(), dockingMarker);
        assertTrue(DockingInterfaceBlock.profiles(tiles).isEmpty());
    }

    private static ShipDesign ringShip(Direction normal, int size) {
        var marker = dockingMarker.setValue(BlockStateProperties.FACING, normal);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < size; y++) {
            for (int u = 0; u < size; u++) {
                if (y == 0 || u == 0 || y == size - 1 || u == size - 1) {
                    var cell = normal.getAxis() == Direction.Axis.X ? new BlockPos(0, y, u) : new BlockPos(u, y, 0);
                    blocks.put(cell, marker);
                }
            }
        }
        var hull = HullRegion.capture(blocks, BlockPos.ZERO);
        return new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
    }

    private static ShipDesign hullShip(Direction normal) {
        var sample = PartFixtures.box(new BlockPos(2, 2, 2));
        var center = new Vec3(1, 1, 1).relative(normal, 1);
        var connector = new PartConnector(PartConnector.Kind.DOCKING, center, normal, 2, 2);
        var part = new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.COMMAND_POD), List.of(connector), List.of(), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
        var anchor = new Vec3(0.5, 0.5, 0.5).with(normal.getAxis(),
                normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 2);
        var origin = BlockPos.containing(anchor.relative(normal.getOpposite(), 0.5));
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        var hull = HullRegion.capture(Map.of(origin, stairs), origin);
        return new ShipDesign(List.of(new ShipDesign.Node(part, PartPose.ROOT, -1), ShipDesign.Node.hull(hull, origin)),
                List.of(new ShipDesign.Link(new Endpoint(0, -1, normal.getOpposite(), anchor),
                        new Endpoint(1, -1, normal, anchor.subtract(Vec3.atLowerCornerOf(origin))), true, false, -1)), 1);
    }
}
