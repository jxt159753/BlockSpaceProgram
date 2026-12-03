package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

public final class ShipWrenchExtrusion {
    public static final TagKey<Block> EXTRUDABLE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "wrench_extrudable"));
    private static final String MESSAGE_PREFIX = "wrench.blockspaceprogram.extrude";

    private ShipWrenchExtrusion() {}

    public static Plan plan(Level level, BlockPos start, BlockState state, Direction face, int limit) {
        if (face.getAxis().isVertical() && ShipAssemblerItem.isHullEditLocked(level, start)) {
            return Plan.rejected(Component.translatable("flight.blockspaceprogram.hull_edit_locked"));
        }
        return plan(state, face, () -> ConnectedHullBlock.collectLayer(level, start, state, limit,
                block -> block.is(EXTRUDABLE), MESSAGE_PREFIX), pos -> ShipAssemblerItem.isHullEditLocked(level, pos),
                pos -> !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || ShipAssemblerItem.isHullEditLocked(level, pos) || !level.getBlockState(pos).canBeReplaced());
    }

    static Plan plan(Map<BlockPos, BlockState> hull, BlockPos start, BlockState state, Direction face, int limit,
            Predicate<BlockPos> occupied) {
        return plan(state, face, () -> ConnectedHullBlock.collectLayer(
                pos -> hull.getOrDefault(pos, Blocks.AIR.defaultBlockState()), start, state, limit,
                block -> block.is(EXTRUDABLE), MESSAGE_PREFIX), pos -> false, occupied);
    }

    private static Plan plan(BlockState state, Direction face,
            Supplier<ConnectedHullBlock.Selection> collect,
            Predicate<BlockPos> locked, Predicate<BlockPos> occupied) {
        if (!face.getAxis().isVertical()) {
            return Plan.rejected(message("vertical"));
        }
        if (!state.is(EXTRUDABLE)) {
            return Plan.rejected(message("unsupported"));
        }
        var selection = collect.get();
        if (selection.error() != null) {
            return Plan.rejected(selection.error());
        }

        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var blocked = new HashSet<BlockPos>();
        for (var entry : selection.blocks().entrySet()) {
            var source = entry.getKey();
            if (locked.test(source)) {
                return Plan.rejected(Component.translatable("flight.blockspaceprogram.hull_edit_locked"));
            }
            var target = source.relative(face);
            blocks.put(target, copyState(entry.getValue()));
            if (occupied.test(target)) {
                blocked.add(target);
            }
        }
        return new Plan(blocks, blocked, null);
    }

    private static BlockState copyState(BlockState state) {
        state = ConnectedHullBlock.visibleState(state);
        if (state.getBlock() instanceof SeparatorTankBlock) {
            return BlockSpaceProgram.FUEL_TANK.get().defaultBlockState()
                    .setValue(FuelTankBlock.TANK_SHAPE, state.getValue(FuelTankBlock.TANK_SHAPE))
                    .setValue(ConnectedHullBlock.COLOR, state.getValue(ConnectedHullBlock.COLOR));
        }
        return state;
    }

    @Nullable
    static Component place(ServerPlayer player, UseOnContext context) {
        var level = player.serverLevel();
        var start = context.getClickedPos();
        var face = context.getClickedFace();
        var plan = plan(level, start, level.getBlockState(start), face, BlockSpaceProgram.maxHullBlocks());
        if (plan.error() != null) {
            return plan.error();
        }
        if (!plan.blocked().isEmpty()) {
            return message("blocked");
        }
        if (!player.getAbilities().mayBuild) {
            return Component.translatable("assembly.blockspaceprogram.world_permission");
        }

        var materials = new LinkedHashMap<Item, Integer>();
        var collision = CollisionContext.of(player);
        for (var entry : plan.blocks().entrySet()) {
            var pos = entry.getKey();
            var state = entry.getValue();
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, face, context.getItemInHand())) {
                return Component.translatable("assembly.blockspaceprogram.world_permission");
            }
            if (!level.isUnobstructed(state, pos, collision)) {
                return message("blocked");
            }
            if (!player.hasInfiniteMaterials()) {
                var item = state.getBlock().asItem();
                if (item == Items.AIR) {
                    return message("no_item", state.getBlock().getName());
                }
                materials.merge(item, 1, Integer::sum);
            }
        }

        var shortage = shortage(player.getInventory(), materials);
        return shortage != null ? shortage : placeLayer(player, face, plan.blocks(), materials);
    }

    @Nullable
    private static Component placeLayer(ServerPlayer player, Direction face, Map<BlockPos, BlockState> blocks,
            Map<Item, Integer> materials) {
        var level = player.serverLevel();
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots) {
            return message("canceled");
        }
        var snapshots = new ArrayList<BlockSnapshot>(blocks.size());
        boolean committed = false;
        try {
            // Stage the layer without placement callbacks, neighbor updates or client packets.
            var captured = level.capturedBlockSnapshots;
            int first = captured.size();
            level.captureBlockSnapshots = true;
            try {
                for (var entry : blocks.entrySet()) {
                    if (!level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_ALL)) {
                        return message("blocked");
                    }
                }
            } finally {
                level.captureBlockSnapshots = false;
                var batch = captured.subList(first, captured.size());
                snapshots.addAll(batch);
                batch.clear();
            }
            for (var entry : blocks.entrySet()) {
                if (!entry.getValue().canSurvive(level, entry.getKey())) {
                    return message("blocked");
                }
            }
            for (var snapshot : snapshots) {
                if (EventHooks.onBlockPlace(player, snapshot, face)) {
                    return message("canceled");
                }
            }
            // Placement listeners can change the targets or spend items before the transaction commits.
            for (var entry : blocks.entrySet()) {
                if (level.getBlockState(entry.getKey()) != entry.getValue()) {
                    return message("canceled");
                }
            }
            var inventory = player.getInventory();
            var shortage = shortage(inventory, materials);
            if (shortage != null) {
                return shortage;
            }
            if (!materials.isEmpty()) {
                materials.forEach((item, count) -> ContainerHelper.clearOrCountMatchingItems(
                        inventory, stack -> stack.is(item), count, false));
                inventory.setChanged();
            }
            committed = true;
        } finally {
            if (!committed) {
                level.restoringBlockSnapshots = true;
                try {
                    for (var snapshot : snapshots.reversed()) {
                        snapshot.restore(Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (var snapshot : snapshots) {
            var pos = snapshot.getPos();
            var state = level.getBlockState(pos);
            state.onPlace(level, pos, snapshot.getState(), false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), snapshot.getState(), state,
                    snapshot.getFlags(), Block.UPDATE_LIMIT);
        }
        return null;
    }

    @Nullable
    private static Component shortage(Inventory inventory, Map<Item, Integer> materials) {
        var missing = new ArrayList<Component>();
        for (var entry : materials.entrySet()) {
            var item = entry.getKey();
            int count = entry.getValue() - inventory.countItem(item);
            if (count > 0) {
                missing.add(message("material", item.getDescription(), count));
            }
        }
        return missing.isEmpty() ? null : message("missing", ComponentUtils.formatList(missing, Component.literal(" · ")));
    }

    private static Component message(String key, Object... args) {
        return Component.translatable(MESSAGE_PREFIX + "." + key, args);
    }

    public record Plan(Map<BlockPos, BlockState> blocks, Set<BlockPos> blocked, @Nullable Component error) {
        private static Plan rejected(Component error) {
            return new Plan(Map.of(), Set.of(), error);
        }
    }
}
