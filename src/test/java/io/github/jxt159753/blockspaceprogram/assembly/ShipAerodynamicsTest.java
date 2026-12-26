package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Side;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShipAerodynamicsTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void incrementalProjectionMatchesAllSixFacesAcrossBatchBoundaries() {
        var cells = new HashMap<BlockPos, BlockState>();
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) cells.put(new BlockPos(x, x % 3, z), Blocks.STONE.defaultBlockState());
        }
        var hull = HullRegion.capture(cells, BlockPos.ZERO);
        var design = new ShipDesign(List.of(Node.hull(hull, BlockPos.ZERO),
                Node.hull(hull, new BlockPos(5, 12, 3)), Node.hull(hull, new BlockPos(10, 24, 6))), List.of(), 1);
        var projected = new ShipAerodynamics.Projection(design, i -> i == 1);
        assertFalse(projected.advance(Long.MIN_VALUE));
        assertTrue(projected.advance(Long.MAX_VALUE));
        var actual = projected.summarize();
        var expected = ShipAerodynamics.project(design, i -> i == 1);
        for (var side : Side.values()) {
            assertEquals(expected.area(side), actual.area(side), 0);
            for (int i = 0; i < 3; i++) assertEquals(expected.exposedArea(side, i), actual.exposedArea(side, i), 0);
        }
        var wind = new Vector3d(4, -2, 5).normalize();
        assertEquals(expected.dragArea(wind), actual.dragArea(wind), 0);
        assertEquals(expected.centerOfPressure(wind, new Vector3d()), actual.centerOfPressure(wind, new Vector3d()));
    }

    @Test
    public void rotatedTemplatePartAndHullShareTheQuarterGrid() {
        var stone = Blocks.STONE.defaultBlockState();
        var part = PartFixtures.box(new BlockPos(2, 1, 1));
        var rotation = PartPose.align(Direction.EAST, Direction.UP, Direction.NORTH, Direction.UP);
        var pose = new PartPose(new BlockPos(1, 4, 4), rotation);
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, stone), BlockPos.ZERO);
        var design = new ShipDesign(List.of(Node.hull(hull, BlockPos.ZERO), new Node(part, pose, -1)), List.of(), 1);

        var projection = ShipAerodynamics.project(design, index -> false);
        assertEquals(2.25, projection.area(Side.POS_Y), 0);
        assertEquals(0.25, projection.exposedArea(Side.POS_Y, 0), 0);
        assertEquals(2.00, projection.exposedArea(Side.POS_Y, 1), 0);
        assertEquals(1.00, projection.exposedArea(Side.NEG_Y, 0), 0);
        assertEquals(1.25, projection.exposedArea(Side.NEG_Y, 1), 0);
        assertEquals(2.25, projection.dragArea(new Vector3d(0, 1, 0)), 0);
    }

    @Test
    public void burnedHullExposesRearPartWithoutChangingDragProjection() {
        var stone = Blocks.STONE.defaultBlockState();
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, stone), BlockPos.ZERO);
        var cabin = PartFixtures.box(new BlockPos(1, 1, 1));
        var design = new ShipDesign(List.of(Node.hull(hull, BlockPos.ZERO),
                new Node(cabin, new PartPose(new BlockPos(0, 4, 0), PartPose.ROOT.rotation()), -1)), List.of(), 1);
        var drag = ShipAerodynamics.project(design, index -> false);
        var heating = new ReentryHeating(design, drag, 650, index -> false);
        var windward = new Vector3d(0, -1, 0);
        var fuel = new double[2];

        var overheated = heating.step(windward, 1, 960, 2, 0.025, fuel);
        assertTrue(overheated.get(0));
        assertFalse(overheated.get(1));
        heating.updateProjection(index -> index == 0);

        assertTrue(heating.step(windward, 1, 960, 2, 0.025, fuel).get(1));
        assertEquals(1, drag.exposedArea(Side.NEG_Y, 0), 0);
        assertEquals(0, drag.exposedArea(Side.NEG_Y, 1), 0);
    }

    @Test
    public void stackedHullBlocksUseTheFrontNodeOnEachSide() {
        var stone = Blocks.STONE.defaultBlockState();
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, stone), BlockPos.ZERO);
        var design = new ShipDesign(List.of(Node.hull(hull, new BlockPos(-2, 3, -1)),
                Node.hull(hull, new BlockPos(-2, 4, -1))), List.of(), 1);

        var projection = ShipAerodynamics.project(design, index -> false);
        assertEquals(1, projection.area(Side.POS_Y), 0);
        assertEquals(0, projection.exposedArea(Side.POS_Y, 0), 0);
        assertEquals(1, projection.exposedArea(Side.POS_Y, 1), 0);
        assertEquals(1, projection.exposedArea(Side.NEG_Y, 0), 0);
        assertEquals(0, projection.exposedArea(Side.NEG_Y, 1), 0);
        assertEquals(2, projection.area(Side.POS_X), 0);
        assertEquals(new Vector3d(-1.5, 5, -0.5),
                projection.centerOfPressure(new Vector3d(0, 1, 0), new Vector3d()));
    }
}
