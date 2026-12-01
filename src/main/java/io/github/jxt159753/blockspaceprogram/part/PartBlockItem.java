package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

public final class PartBlockItem extends BlockItem {
    private final int usageLines;

    public PartBlockItem(Block block, Properties properties, int usageLines) {
        super(block, properties);
        this.usageLines = usageLines;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Block block = getBlock();
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (PartTooltips.appendDescription(tooltip, path, usageLines)) {
            PartTooltips.appendBlockStats(block.defaultBlockState(), tooltip);
        }
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
