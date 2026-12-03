package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.CollisionCellBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Gives Sable's collision cells a contact callback when Sable is installed. */
public final class SableCollisionCellBlock extends CollisionCellBlock implements BlockWithSubLevelCollisionCallback {
    private static final BlockSubLevelCollisionCallback CONTACT = (cell, otherCell, point, speed) -> {
        var system = SubLevelPhysicsSystem.getCurrentlySteppingSystem();
        SableShipFlight.recordImpact(system.getLevel(), cell, otherCell, point, speed);
        return BlockSubLevelCollisionCallback.CollisionResult.NONE;
    };

    public static CollisionCellBlock create(Properties properties) {
        return new SableCollisionCellBlock(properties);
    }

    private SableCollisionCellBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entityContext && entityContext.getEntity() instanceof Player player) {
            for (var hand : InteractionHand.values()) {
                var item = player.getItemInHand(hand);
                if (item.is(BlockSpaceProgram.SHIP_ASSEMBLER.get()) && ShipWrenchSettings.get(item).mode().targetsCollisionCells()) {
                    return getCollisionShape(state, level, pos, context);
                }
            }
        }
        return super.getShape(state, level, pos, context);
    }

    @Override
    public BlockSubLevelCollisionCallback sable$getCallback() {
        return CONTACT;
    }
}
