package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayDeque;
import java.util.HashSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.BeforeClass;
import org.junit.Test;

public class StationHullTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void allSizesHaveOneConnectedHullWithOpposingPortsAndAHollowShaft() {
        for (int size : new int[]{16000, 32000, 64000}) {
            var hull = StationHull.layout(size, Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.PISTON.defaultBlockState());
            assertEquals(size, hull.size());
            assertEquals(-128, hull.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow());
            assertEquals(127, hull.keySet().stream().mapToInt(BlockPos::getX).max().orElseThrow());
            assertEquals(Direction.EAST, hull.get(new BlockPos(8, 2, 0)).getValue(BlockStateProperties.FACING));
            assertEquals(Direction.WEST, hull.get(new BlockPos(9, 2, 0)).getValue(BlockStateProperties.FACING));
            assertFalse(hull.containsKey(new BlockPos(42, 0, 0)));
            var unvisited = new HashSet<>(hull.keySet());
            var queue = new ArrayDeque<BlockPos>();
            queue.add(new BlockPos(-128, 2, 0));
            unvisited.remove(queue.getFirst());
            while (!queue.isEmpty()) {
                var current = queue.removeFirst();
                for (var side : Direction.values()) {
                    var neighbor = current.relative(side);
                    if (unvisited.remove(neighbor)) queue.addLast(neighbor);
                }
            }
            assertTrue("Detached geometry at size " + size, unvisited.isEmpty());
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void unsupportedSizesAreRejectedBeforeGeneratingBlocks() {
        StationHull.layout(90000, Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.PISTON.defaultBlockState());
    }
}
