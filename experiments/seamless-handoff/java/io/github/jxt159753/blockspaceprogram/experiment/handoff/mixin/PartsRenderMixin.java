package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.client.PartRenderingClient$AssembledShipRenderer")
abstract class PartsRenderMixin {
    @Inject(method = "render(Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void bsp$replaceRender(AssembledShipEntity ship, float yaw, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (LiveHandoff.hides(ship)) {
            callback.cancel();
        }
    }
}
