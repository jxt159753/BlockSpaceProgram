package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SolarPanelBlock;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public final class ShipWrenchRotation {
    private static final TagKey<Block> ROTATABLE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "wrench_rotatable"));

    private ShipWrenchRotation() {}

    public static Plan plan(Level level, Player player, BlockPos pos, BlockState state, Scope scope, int limit,
            Direction direction) {
        var selection = select(level, pos, state, scope, limit);
        if (selection.error() != null) {
            return new Plan(Set.of(), Map.of(), selection.error());
        }
        var positions = selection.blocks().keySet();
        if (!ConnectedHullBlock.canEdit(level, player, positions)) {
            return new Plan(positions, Map.of(), Component.translatable("assembly.blockspaceprogram.world_permission"));
        }

        var changes = new HashMap<BlockPos, BlockState>();
        var failure = Failure.NOT_ROTATABLE;
        for (var entry : selection.blocks().entrySet()) {
            var original = entry.getValue();
            if (!original.is(ROTATABLE)) {
                continue;
            }
            var requested = orient(original, direction);
            Failure reason;
            if (requested == null) {
                reason = Failure.UNSUPPORTED_DIRECTION;
            } else if (requested == original) {
                reason = Failure.ALREADY_ALIGNED;
            } else {
                var target = entry.getKey();
                var updated = Block.updateFromNeighbourShapes(requested, level, target);
                if (updated.is(original.getBlock()) && orient(updated, direction) == updated && updated.canSurvive(level, target)) {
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

    private static ConnectedHullBlock.Selection select(Level level, BlockPos pos, BlockState state, Scope scope, int limit) {
        var block = state.getBlock();
        if (block instanceof SeparatorTankBlock || block instanceof InterstageShroudBlock) {
            return ((ConnectedHullBlock) block).collect(level, pos, state, scope, limit);
        }
        return new ConnectedHullBlock.Selection(Map.of(pos, state), null);
    }

    @Nullable
    static BlockState orient(BlockState state, Direction direction) {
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
