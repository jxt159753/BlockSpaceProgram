package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.fml.ModList;

public final class ShipAssemblerItem extends Item {
    public ShipAssemblerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PartTooltips.appendDescription(tooltip, "ship_assembler", 2);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        boolean sable = ModList.get().isLoaded("sable");
        if (sable && SableHullInteractions.inSubLevel(context.getLevel(), context.getClickedPos())) {
            return InteractionResult.PASS;
        }
        if (context.getLevel().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }
        if (!sable) {
            player.displayClientMessage(Component.translatable("assembly.blockspaceprogram.hull_requires_sable"), true);
            return InteractionResult.FAIL;
        }
        if (!AssemblyNetworking.supportsHullPreview(player)) {
            player.displayClientMessage(Component.translatableWithFallback("assembly.blockspaceprogram.hull_preview_requires_client",
                    "Update BlockSpaceProgram on the client to preview and assemble this hull."), true);
            return InteractionResult.FAIL;
        }
        var target = new HullAssembly.Target(player.serverLevel(), context.getClickedPos(), context.getClickLocation());
        if (!target.canUse(player)) {
            player.displayClientMessage(Component.translatable("assembly.blockspaceprogram.world_permission"), true);
            return InteractionResult.FAIL;
        }
        var inspection = HullAssembly.inspect(target);
        if (inspection.error() != null) {
            player.displayClientMessage(inspection.error(), true);
        }
        if (inspection.snapshot() == null) {
            return InteractionResult.FAIL;
        }
        AssemblyMenu.openHull(player, target, inspection.snapshot(), inspection.error());
        return InteractionResult.CONSUME;
    }
}
