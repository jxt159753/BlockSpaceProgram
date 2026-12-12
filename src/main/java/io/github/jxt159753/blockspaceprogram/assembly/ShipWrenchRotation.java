package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SolarPanelBlock;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public final class ShipWrenchRotation {
    private static final TagKey<Block> ROTATABLE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "wrench_rotatable"));

    private ShipWrenchRotation() {}

    public static Plan plan(Level level, Player player, BlockPos pos, BlockState state, Scope scope, int limit,
            Direction direction) {
        return plan(select(pos, state, hull -> hull.collect(level, pos, state, scope, limit)), direction, player, level);
    }

    static Plan plan(Map<BlockPos, BlockState> blocks, BlockPos pos, BlockState state, Scope scope, int limit,
            Direction direction) {
        var selection = select(pos, state, hull -> hull.collect(cell -> blocks.getOrDefault(cell, Blocks.AIR.defaultBlockState()), pos, state, scope, limit));
        return plan(selection, direction, (target, requested) -> requested);
    }

    private static Plan plan(ConnectedHullBlock.Selection selection, Direction direction, Player player, Level level) {
        if (selection.error() == null && !ConnectedHullBlock.canEdit(level, player, selection.blocks().keySet())) {
            return new Plan(selection.blocks().keySet(), Map.of(), Component.translatable("assembly.blockspaceprogram.world_permission"));
        }
        return plan(selection, direction, (target, requested) -> {
            var updated = Block.updateFromNeighbourShapes(requested, level, target);
            return updated.is(requested.getBlock()) && orient(updated, direction) == updated && updated.canSurvive(level, target)
                    ? updated : null;
        });
    }

    private static Plan plan(ConnectedHullBlock.Selection selection, Direction direction,
            BiFunction<BlockPos, BlockState, BlockState> prepare) {
        if (selection.error() != null) {
            return new Plan(Set.of(), Map.of(), selection.error());
        }
        var positions = selection.blocks().keySet();
        var changes = new HashMap<BlockPos, BlockState>();
        var failure = Failure.NOT_ROTATABLE;
        for (var entry : selection.blocks().entrySet()) {
            var original = entry.getValue();
            if (!original.is(ROTATABLE)) {
                continue;
            }
            var requested = original.getBlock() instanceof JointBlock.Axial
                    && original.getValue(BlockStateProperties.FACING) == direction
                    ? JointBlock.Axial.turnAxis(original) : orient(original, direction);
            Failure reason;
            if (requested == null) {
                reason = Failure.UNSUPPORTED_DIRECTION;
            } else if (requested == original) {
                reason = Failure.ALREADY_ALIGNED;
            } else {
                var target = entry.getKey();
                var updated = prepare.apply(target, requested);
                if (updated != null) {
                    changes.put(target, updated);
                    continue;
                }
                reason = Failure.CANNOT_SURVIVE;
            }
            // For a mixed selection, report a rejected rotation before a block that already faces the right way.
            if (reason.ordinal() > failure.ordinal()) {
                failure = reason;
            }
        }
        return new Plan(positions, changes, changes.isEmpty() ? Component.translatable(failure.message) : null);
    }

    private static ConnectedHullBlock.Selection select(BlockPos pos, BlockState state,
            Function<ConnectedHullBlock, ConnectedHullBlock.Selection> collect) {
        var block = state.getBlock();
        if (block instanceof SeparatorTankBlock) {
            return collect.apply((ConnectedHullBlock) block);
        }
        return new ConnectedHullBlock.Selection(Map.of(pos, state), null);
    }

    @Nullable
    static BlockState orient(BlockState state, Direction direction) {
        if (state.getBlock() instanceof JointBlock) {
            return JointBlock.withFacing(state, direction);
        }
        if (state.getBlock() instanceof SolarPanelBlock) {
            return SolarPanelBlock.withFacing(state, direction);
        }
        var definition = state.getBlock().getStateDefinition();
        var facing = definition.getProperty("facing");
        if (facing != null && facing.getValueClass() == Direction.class) {
            return setAllowedValue(state, facing, direction);
        }
        var axis = definition.getProperty("axis");
        if (axis != null && axis.getValueClass() == Direction.Axis.class) {
            return setAllowedValue(state, axis, direction.getAxis());
        }
        return null;
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState setAllowedValue(BlockState state, Property<T> property, Comparable<?> requested) {
        for (var value : property.getPossibleValues()) {
            if (value.equals(requested)) {
                return state.setValue(property, value);
            }
        }
        return null;
    }

    public record Plan(Set<BlockPos> positions, Map<BlockPos, BlockState> changes, @Nullable Component error) {}

    private enum Failure {
        NOT_ROTATABLE("wrench.blockspaceprogram.rotate_not_rotatable"),
        ALREADY_ALIGNED("wrench.blockspaceprogram.rotate_already_aligned"),
        UNSUPPORTED_DIRECTION("wrench.blockspaceprogram.rotate_unsupported_direction"),
        CANNOT_SURVIVE("wrench.blockspaceprogram.rotate_cannot_survive");

        private final String message;

        Failure(String message) {
            this.message = message;
        }
    }
}
