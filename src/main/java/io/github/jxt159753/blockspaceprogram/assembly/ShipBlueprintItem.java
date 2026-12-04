package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class ShipBlueprintItem extends Item {
    public ShipBlueprintItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ShipDesign design = stack.get(BlockSpaceProgram.SHIP_DESIGN);
        boolean component = design != null && !design.hasCommandNode();
        if (component) {
            tooltip.add(Component.translatable("item.blockspaceprogram.ship_blueprint.component"));
        }
        if (!PartTooltips.appendDescription(tooltip, component ? "component_blueprint" : "ship_blueprint", component ? 1 : 2)) {
            return;
        }
        if (design == null) {
            tooltip.add(Component.translatable("item.blockspaceprogram.ship_blueprint.blank"));
            return;
        }
        String summary = component ? "counts" : "summary";
        tooltip.add(Component.translatable("item.blockspaceprogram.ship_blueprint." + summary, design.partCount(), design.stageCount()));
        int hullBlocks = design.hullBlockCount();
        if (hullBlocks > 0) {
            tooltip.add(Component.translatable("item.blockspaceprogram.ship_blueprint.hull_blocks", hullBlocks));
        }
    }
}
