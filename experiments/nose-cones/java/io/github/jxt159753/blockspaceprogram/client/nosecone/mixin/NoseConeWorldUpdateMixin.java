package io.github.jxt159753.blockspaceprogram.client.nosecone.mixin;

import io.github.jxt159753.blockspaceprogram.client.NoseConeWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class NoseConeWorldUpdateMixin {
    @Inject(method = "sendBlockUpdated", at = @At("TAIL"))
    private void bsp$noseConeChanged(BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo info) {
        NoseConeWorld.changed((ClientLevel) (Object) this, pos, before, after);
    }
}
