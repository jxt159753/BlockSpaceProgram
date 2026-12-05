package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaternionf;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class AssemblyViewportTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void picksTheFrontPartAndItsVisibleFaceFromEitherSide() {
        var part = PartFixtures.box(new BlockPos(1, 1, 1));
        var north = new ShipDesign.Node(part, PartPose.ROOT, -1);
        var south = new ShipDesign.Node(part, new PartPose(new BlockPos(0, 0, 4), OctahedralGroup.IDENTITY), -1);
        var link = new ShipDesign.Link(
                new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)),
                new ShipDesign.Endpoint(1, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                true, false, -1);
        var design = new ShipDesign(List.of(north, south), List.of(link), 1);
        var viewport = new AssemblyViewport(0, 0, 100, 100);

        var facingSouth = new AssemblyViewport.Frame(design.bounds(), new Quaternionf(), 20);
        var fromSouth = viewport.pick(facingSouth, design, 50, 50);
        assertEquals(1, fromSouth.node());
        assertEquals(Direction.SOUTH, fromSouth.normal());

        var facingNorth = new AssemblyViewport.Frame(design.bounds(), new Quaternionf().rotationY(Mth.PI), 20);
        var fromNorth = viewport.pick(facingNorth, design, 50, 50);
        assertEquals(0, fromNorth.node());
        assertEquals(Direction.NORTH, fromNorth.normal());
    }

    @Test
    public void drawsOneOuterPerimeterPerCutAndSkipsBothFairingLinks() {
        var cut = new ArrayList<ShipDesign.CutFace>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                cut.add(new ShipDesign.CutFace(new BlockPos(x, 0, z), Direction.UP));
            }
        }
        var design = layout(4, List.of(link(0, 1, cut), link(0, 2, cut), link(0, 3, cut)));
        var fairing = new HullFairings.Group(List.of(2, 3), List.of(1, 2), 0, Direction.UP, Vec3.ZERO);
        var outlines = AssemblySeparations.outlines(design, List.of(fairing));
        assertEquals(1, outlines.size());
        assertEquals(0, outlines.getFirst().link());
        var perimeter = outlines.getFirst().edges();
        assertEquals(4, perimeter.size());
        for (var edge : perimeter) {
            assertEquals(3, edge.start().distanceTo(edge.end()), 0);
            assertEquals(1, edge.start().y, 0);
            assertEquals(1, edge.end().y, 0);
        }
    }

    @Test
    public void outlinesTheInterfaceOfAStagedPartConnectionWithoutCutFaces() {
        var box = PartFixtures.box(new BlockPos(1, 1, 1));
        var connector = new PartConnector(PartConnector.Kind.SEPARATION, new Vec3(0, 0.5, 0.5), Direction.WEST, 1, 1);
        var part = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), box.types(),
                List.of(connector), box.engines(), box.displayModel(), box.name(), box.parachutes(), box.rcs(), box.landingLegs());
        var first = new ShipDesign.Node(box, PartPose.ROOT, -1);
        var second = new ShipDesign.Node(part, new PartPose(new BlockPos(4, 0, 0), OctahedralGroup.IDENTITY), -1);
        var link = new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.EAST, new Vec3(1, 0.5, 0.5)),
                new ShipDesign.Endpoint(1, 0, Direction.WEST, connector.center()), true, true, 0);
        var outlines = AssemblySeparations.outlines(new ShipDesign(List.of(first, second), List.of(link), 1), List.of());
        assertEquals(1, outlines.size());
        assertEquals(4, outlines.getFirst().edges().size());
        for (var edge : outlines.getFirst().edges()) {
            assertEquals(1, edge.start().x, 0);
            assertEquals(1, edge.end().x, 0);
            assertEquals(1, edge.start().distanceTo(edge.end()), 0);
        }
    }

    @Test
    public void detachFocusFollowsTheRootComponentAndKeepsDetachedDescendants() {
        var design = layout(5, List.of(link(1, 0), link(1, 2), link(2, 3), link(0, 4)));
        assertEquals(List.of(1, 2, 3), AssemblySeparations.detachedNodes(design, 0).stream().boxed().toList());
        assertEquals(List.of(4), AssemblySeparations.detachedNodes(design, 3).stream().boxed().toList());

        var bypass = layout(5, List.of(link(1, 0), link(1, 2), link(2, 3), link(0, 4), link(3, 0)));
        assertEquals(List.of(), AssemblySeparations.detachedNodes(bypass, 0).stream().boxed().toList());
    }

    @Test
    public void colorsEachNeighborDifferentlyWhenEightColorsSuffice() {
        var links = new ArrayList<ShipDesign.Link>();
        for (int node = 0; node < 8; node++) {
            for (int neighbor = 0; neighbor < node; neighbor++) {
                links.add(link(neighbor, node));
            }
        }
        var colors = AssemblyColors.segmentColors(layout(8, links));
        assertEquals(8, IntStream.of(colors).distinct().count());
        for (var link : links) {
            assertNotEquals(colors[link.first().node()], colors[link.second().node()]);
        }
    }

    private static ShipDesign layout(int count, List<ShipDesign.Link> links) {
        var part = PartFixtures.box(new BlockPos(1, 1, 1));
        var node = new ShipDesign.Node(part, PartPose.ROOT, -1);
        return new ShipDesign(Collections.nCopies(count, node), links, 1);
    }

    private static ShipDesign.Link link(int first, int second) {
        return link(first, second, List.of());
    }

    private static ShipDesign.Link link(int first, int second, List<ShipDesign.CutFace> faces) {
        return new ShipDesign.Link(new ShipDesign.Endpoint(first, -1, Direction.UP, Vec3.ZERO),
                new ShipDesign.Endpoint(second, -1, Direction.DOWN, Vec3.ZERO), true, true, 0, faces);
    }
}
