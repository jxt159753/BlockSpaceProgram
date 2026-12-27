package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

public final class ShipAssemblerItem extends Item {
    public static final String WHEEL_KEY = "key.blockspaceprogram.ship_wrench";

    private static BooleanSupplier creativeTooltips = () -> false;

    public static void setCreativeTooltips(BooleanSupplier check) {
        creativeTooltips = check;
    }

    public ShipAssemblerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var settings = ShipWrenchSettings.get(stack);
        boolean creative = creativeTooltips.getAsBoolean();
        var summary = switch (settings.mode()) {
            case ROTATE -> Component.translatable("wrench.blockspaceprogram.rotation_settings", settings.mode().label(),
                    settings.scope().label(), settings.direction().label());
            case EXTRUDE -> Component.translatable("wrench.blockspaceprogram.settings", settings.mode().label(), Scope.LAYER.label());
            case CARRY, DELETE, REFUEL -> settings.mode().label();
            default -> Component.translatable("wrench.blockspaceprogram.settings", settings.mode().label(), settings.scope().label());
        };
        if (settings.mode() != Mode.REFUEL || creative) tooltip.add(summary.copy().withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.blockspaceprogram.ship_assembler.usage.1", Component.keybind(WHEEL_KEY))
                .withStyle(ChatFormatting.GRAY));
        if (PartTooltips.appendDescription(tooltip, "ship_assembler", 0)) {
            for (int line = 2; line <= 12; line++) {
                if (line != 11 || creative) tooltip.add(PartTooltips.text("ship_assembler.usage." + line));
            }
        } else {
            switch (settings.mode()) {
                case FUNCTION -> tooltip.add(PartTooltips.text("ship_assembler.usage.12"));
                case CARRY -> tooltip.add(PartTooltips.text("ship_assembler.usage.9"));
                case DELETE -> tooltip.add(PartTooltips.text("ship_assembler.usage.10"));
                case REFUEL -> {
                    if (creative) tooltip.add(PartTooltips.text("ship_assembler.usage.11"));
                }
                default -> {}
            }
            tooltip.add(PartTooltips.detailsHint());
        }
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        var settings = ShipWrenchSettings.get(stack);
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (settings.mode() == Mode.EXTRUDE) {
            if (context.getPlayer() instanceof ServerPlayer player) {
                var error = ShipWrenchExtrusion.place(player, context);
                if (error != null) {
                    player.displayClientMessage(error, true);
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (settings.mode() == Mode.ROTATE) {
            if (context.getPlayer() instanceof ServerPlayer player) {
                rotate(player, pos, settings);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (settings.mode().usesScope()) {
            var state = level.getBlockState(pos);
            if (settings.mode() == Mode.FUNCTION && !(state.getBlock() instanceof DockingInterfaceBlock)) {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    player.displayClientMessage(Component.translatable("assembly.blockspaceprogram.hull_edit_function"), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (settings.mode() == Mode.SHAPE && state.getBlock() instanceof FairingBaseBlock) {
                if (context.getPlayer() instanceof ServerPlayer player && !isHullEditLocked(level, pos)) {
                    cycleNoseStyle(player, pos, state);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (NoseConeBlock.isVisibleNose(state)) {
                if (context.getPlayer() instanceof ServerPlayer player && !isHullEditLocked(level, pos)) {
                    useOnNose(player, pos, state, settings);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!(state.getBlock() instanceof ConnectedHullBlock hull)) {
                return InteractionResult.PASS;
            }
            if (context.getPlayer() instanceof ServerPlayer player && !isHullEditLocked(level, pos)) {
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
        if (inspection.snapshot() == null) {
            if (inspection.error() != null) {
                player.displayClientMessage(inspection.error(), true);
            }
            return InteractionResult.FAIL;
        }
        AssemblyMenu.openHull(player, target, inspection.snapshot());
        return InteractionResult.CONSUME;
    }

    public static boolean isHullEditLocked(Level level, BlockPos pos) {
        return ModList.get().isLoaded("sable") && SableHullInteractions.inSubLevel(level, pos);
    }

    private static void useOnNose(ServerPlayer player, BlockPos pos, BlockState state, ShipWrenchSettings settings) {
        var level = player.serverLevel();
        switch (settings.mode()) {
            case VIEW -> player.displayClientMessage(MarkerShellAssembly.inspect(level, pos, state), true);
            case SHAPE -> cycleNoseStyle(player, pos, state);
            case PAINT -> ConnectedHullBlock.edit(level, player, Map.of(pos, state), NoseConeBlock.COLOR, settings.color());
            default -> {}
        }
    }

    private static void cycleNoseStyle(ServerPlayer player, BlockPos pos, BlockState state) {
        var next = state.getValue(NoseConeBlock.STYLE).next();
        var selection = Map.of(pos, state);
        if (ConnectedHullBlock.apply(player.serverLevel(), player, selection, ConnectedHullBlock.shaped(selection, state))) {
            player.displayClientMessage(Component.translatable("wrench.blockspaceprogram.shape_changed", next.label()), true);
        }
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
            case FUNCTION -> {
                var changes = DockingInterfaceBlock.switchFunction(blocks, pos);
                if (ConnectedHullBlock.apply(level, player, blocks, changes)) {
                    var key = DockingInterfaceBlock.isPort(state) ? "hatch" : "port";
                    player.displayClientMessage(Component.translatable("docking_interface.blockspaceprogram." + key,
                            changes.size()), true);
                }
            }
            case SHAPE -> ConnectedHullBlock.editShape(level, player, blocks, state);
            case PAINT -> ConnectedHullBlock.apply(level, player, blocks, ConnectedHullBlock.painted(blocks, settings.color()));
            default -> {}
        }
    }

    private static void rotate(ServerPlayer player, BlockPos pos, ShipWrenchSettings settings) {
        var level = player.serverLevel();
        if (isHullEditLocked(level, pos)) {
            player.displayClientMessage(Component.translatable("flight.blockspaceprogram.hull_edit_locked"), true);
            return;
        }
        var direction = settings.direction().resolve(player.getDirection());
        var plan = ShipWrenchRotation.plan(level, player, pos, level.getBlockState(pos), settings.scope(),
                BlockSpaceProgram.maxHullBlocks(), direction);
        if (plan.error() != null) {
            player.displayClientMessage(plan.error(), true);
            return;
        }
        plan.changes().forEach((target, state) -> level.setBlock(target, state, Block.UPDATE_ALL));
    }
}
