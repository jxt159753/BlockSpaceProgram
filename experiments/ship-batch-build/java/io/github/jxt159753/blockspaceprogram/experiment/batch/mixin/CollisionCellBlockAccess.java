package io.github.jxt159753.blockspaceprogram.experiment.batch.mixin;

import io.github.jxt159753.blockspaceprogram.collision.CollisionCellBlock;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = CollisionCellBlock.class, remap = false)
public interface CollisionCellBlockAccess {
    @Invoker("state")
    BlockState bsp$cellState(Cell cell);
}
