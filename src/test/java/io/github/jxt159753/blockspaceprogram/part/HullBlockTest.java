package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class HullBlockTest {
    private static DockingInterfaceBlock port;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        var items = (MappedRegistry<Item>) BuiltInRegistries.ITEM;
        blocks.unfreeze();
        items.unfreeze();
        try {
            port = Registry.register(blocks, "bsp_test:hatch_port", new DockingInterfaceBlock(BlockBehaviour.Properties.of()));
            var item = Registry.register(items, "bsp_test:hatch_port", new BlockItem(port, new Item.Properties()));
            item.registerBlocks(Item.BY_BLOCK, item);
        } finally {
            items.freeze();
            blocks.freeze();
        }
    }

    @Test
    public void allowsTheStatelessHatchInEitherPositionWithoutAllowingStorage() {
        var level = EmptyBlockGetter.INSTANCE;
        var pos = BlockPos.ZERO;
        var state = port.defaultBlockState();
        assertTrue(DockingInterfaceBlock.isPort(state));
        assertTrue(HullBlock.canCapture(level, pos, state));
        assertNull(port.newBlockEntity(pos, state));
        for (var mode : DockingInterfaceBlock.Mode.values()) {
            var cell = state.setValue(DockingInterfaceBlock.MODE, mode);
            assertTrue(HullBlock.canCapture(level, pos, cell));
            boolean open = mode == DockingInterfaceBlock.Mode.OPEN;
            assertEquals(open, cell.getCollisionShape(level, pos).isEmpty());
            assertEquals(open, cell.getOcclusionShape(level, pos).isEmpty());
            assertEquals(open, cell.propagatesSkylightDown(level, pos));
            assertEquals(open, cell.getLightBlock(level, pos) == 0);
        }
        assertTrue(HullBlock.canCapture(level, pos, Blocks.IRON_BLOCK.defaultBlockState()));
        assertFalse(HullBlock.canCapture(level, pos, Blocks.CHEST.defaultBlockState()));
        assertFalse(HullBlock.canCapture(level, pos, Blocks.FURNACE.defaultBlockState()));
        assertFalse(HullBlock.canCapture(level, pos, Blocks.BEDROCK.defaultBlockState()));
    }
}
