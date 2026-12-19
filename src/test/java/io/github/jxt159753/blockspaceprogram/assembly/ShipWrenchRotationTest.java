package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ShipWrenchRotationTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void rotatesByFacingNameAndKeepsOtherProperties() {
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        var rotated = ShipWrenchRotation.orient(stairs, Direction.WEST);

        assertEquals(Direction.WEST, rotated.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertTrue(rotated.getValue(BlockStateProperties.WATERLOGGED));
        assertNull(ShipWrenchRotation.orient(stairs, Direction.UP));
        assertSame(rotated, ShipWrenchRotation.orient(rotated, Direction.WEST));
    }

    @Test
    public void usesTheAxisOfTheRequestedDirection() {
        var log = Blocks.OAK_LOG.defaultBlockState();

        assertEquals(Direction.Axis.X, ShipWrenchRotation.orient(log, Direction.EAST).getValue(BlockStateProperties.AXIS));
        assertEquals(Direction.Axis.Z, ShipWrenchRotation.orient(log, Direction.SOUTH).getValue(BlockStateProperties.AXIS));
        assertSame(log, ShipWrenchRotation.orient(log, Direction.DOWN));
        assertNull(ShipWrenchRotation.orient(Blocks.OAK_PLANKS.defaultBlockState(), Direction.NORTH));
    }
}
