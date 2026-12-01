package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

public final class ShipAssemblerItem extends Item {
    public static final String WHEEL_KEY = "key.blockspaceprogram.ship_wrench";

    public ShipAssemblerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var settings = ShipWrenchSettings.get(stack);
        tooltip.add(Component.translatable("wrench.blockspaceprogram.settings", settings.mode().label(), settings.scope().label())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.blockspaceprogram.ship_assembler.usage.1", Component.keybind(WHEEL_KEY))
                .withStyle(ChatFormatting.GRAY));
        if (PartTooltips.appendDescription(tooltip, "ship_assembler", 0)) {
            for (int line = 2; line <= 6; line++) {
                tooltip.add(PartTooltips.text("ship_assembler.usage." + line));
            }
        } else {
            tooltip.add(PartTooltips.detailsHint());
        }
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        var settings = ShipWrenchSettings.get(stack);
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (settings.mode().usesScope()) {
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ConnectedHullBlock hull)) {
                return InteractionResult.PASS;
            }
            if (context.getPlayer() instanceof ServerPlayer player) {
                useOnHull(player, pos, state, hull, settings);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (settings.mode() != Mode.ASSEMBLE || isHullEditLocked(level, pos)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }
        if (!ModList.get().isLoaded("sable")) {
            player.displayClientMessage(Component.translatable("assembly.blockspaceprogram.hull_requires_sable"), true);
            return InteractionResult.FAIL;
        }
        if (!AssemblyNetworking.supportsHullPreview(player)) {
            player.displayClientMessage(Component.translatableWithFallback("assembly.blockspaceprogram.hull_preview_requires_client",
                    "Update BlockSpaceProgram on the client to preview and assemble this hull."), true);
            return InteractionResult.FAIL;
        }
        var target = new HullAssembly.Target(player.serverLevel(), pos, context.getClickLocation());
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

    public static boolean isHullEditLocked(Level level, BlockPos pos) {
        return ModList.get().isLoaded("sable") && SableHullInteractions.inSubLevel(level, pos);
    }

    private static void useOnHull(ServerPlayer player, BlockPos pos, BlockState state,
            ConnectedHullBlock hull, ShipWrenchSettings settings) {
        var level = player.serverLevel();
        var selection = hull.collect(level, pos, state, settings.scope(), BlockSpaceProgram.maxHullBlocks());
        if (selection.error() != null) {
            player.displayClientMessage(selection.error(), true);
            return;
        }
        var blocks = selection.blocks();
        switch (settings.mode()) {
            case VIEW -> player.displayClientMessage(hull.selectionStatus(blocks.values()), true);
            case SHAPE -> ConnectedHullBlock.edit(level, player, blocks, ConnectedHullBlock.SHAPE,
                    state.getValue(ConnectedHullBlock.SHAPE).next());
            case PAINT -> {
                ItemStack dye = ItemStack.EMPTY;
                if (!player.getAbilities().instabuild) {
                    var dyeItem = DyeItem.byColor(settings.color());
                    dye = findDye(player, dyeItem);
                    if (dye.isEmpty()) {
                        player.displayClientMessage(Component.translatable("wrench.blockspaceprogram.missing_dye",
                                dyeItem.getDescription()), true);
                        return;
                    }
                }
                if (ConnectedHullBlock.edit(level, player, blocks, ConnectedHullBlock.COLOR, settings.color())) {
                    dye.consume(1, player);
                    player.getInventory().setChanged();
                }
            }
            default -> {}
        }
    }

    private static ItemStack findDye(ServerPlayer player, DyeItem dye) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(dye)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
