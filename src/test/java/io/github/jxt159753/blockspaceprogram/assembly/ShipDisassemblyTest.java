package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Quaterniond;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ShipDisassemblyTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void keepsTheNearestClearPlacement() {
        assertEquals(0, ShipDisassembly.firstClearLift(lift -> true));
    }

    @Test
    public void prefersOneBlockOfLiftWhenItClearsTheObstruction() {
        assertEquals(1, ShipDisassembly.firstClearLift(lift -> lift >= 1));
    }

    @Test
    public void triesTwoBlocksWhenBothLowerPlacementsAreBlocked() {
        assertEquals(2, ShipDisassembly.firstClearLift(lift -> lift >= 2));
    }

    @Test
    public void rejectsPlacementIfItNeedsMoreThanTwoBlocksOfLift() {
        assertEquals(-1, ShipDisassembly.firstClearLift(lift -> lift >= 3));
    }

    @Test
    public void snapsNearEveryProperCubeRotation() {
        for (var rotation : OctahedralGroup.values()) {
            if (!ShipCollisionLayout.isRotation(rotation)) {
                continue;
            }
            var pose = new Quaterniond(PartPose.orientation(rotation)).rotateX(Math.toRadians(9.9));
            var oppositeSign = new Quaterniond(-pose.x, -pose.y, -pose.z, -pose.w);
            assertEquals(rotation, PartPose.nearestRotation(pose, Math.toRadians(10)));
            assertEquals(rotation, PartPose.nearestRotation(oppositeSign, Math.toRadians(10)));
            assertEquals(rotation, PartPose.nearestRotation(pose.rotateX(Math.toRadians(0.1)), Math.toRadians(10)));
            assertNull(PartPose.nearestRotation(pose.rotateX(Math.toRadians(0.1)), Math.toRadians(10)));
        }
    }

    @Test
    public void rotatesStairFacingAndHalfWhenRepresentable() {
        var stair = Blocks.STONE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        var yaw = PartPose.align(Direction.UP, Direction.NORTH, Direction.UP, Direction.EAST);
        var upsideDown = PartPose.align(Direction.UP, Direction.NORTH, Direction.DOWN, Direction.SOUTH);
        var sideways = PartPose.align(Direction.UP, Direction.NORTH, Direction.EAST, Direction.NORTH);
        assertEquals(stair.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), ShipDisassembly.rotate(stair, yaw));
        assertEquals(stair.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                .setValue(BlockStateProperties.HALF, Half.TOP), ShipDisassembly.rotate(stair, upsideDown));
        assertNull(ShipDisassembly.rotate(stair, sideways));
    }

    @Test
    public void rotatesOrientationPropertiesOutOfTheHorizontalPlane() {
        var tilt = PartPose.align(Direction.UP, Direction.NORTH, Direction.EAST, Direction.NORTH);
        var log = Blocks.OAK_LOG.defaultBlockState();
        assertEquals(log.setValue(BlockStateProperties.AXIS, Direction.Axis.X), ShipDisassembly.rotate(log, tilt));
        var observer = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        assertEquals(observer.setValue(BlockStateProperties.FACING, Direction.EAST), ShipDisassembly.rotate(observer, tilt));
    }
}
