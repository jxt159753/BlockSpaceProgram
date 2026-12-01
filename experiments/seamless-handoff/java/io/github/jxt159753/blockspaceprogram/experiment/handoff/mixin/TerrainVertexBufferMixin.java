package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.github.jxt159753.blockspaceprogram.client.HandoffTerrainBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VertexBuffer.class)
abstract class TerrainVertexBufferMixin {
    @Shadow private int vertexBufferId;
    @Shadow private int indexBufferId;
    @Shadow private int arrayObjectId;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenBuffers()I"))
    private int bsp$lazyBuffer(Operation<Integer> original) {
        return HandoffTerrainBuffers.creating() ? 0 : original.call();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenVertexArrays()I"))
    private int bsp$lazyArray(Operation<Integer> original) {
        return HandoffTerrainBuffers.creating() ? 0 : original.call();
    }

    @Inject(method = "bind", at = @At("HEAD"))
    private void bsp$allocateForUpload(CallbackInfo callback) {
        if (arrayObjectId == 0) {
            vertexBufferId = GlStateManager._glGenBuffers();
            indexBufferId = GlStateManager._glGenBuffers();
            arrayObjectId = GlStateManager._glGenVertexArrays();
        }
    }

    @Inject(method = "close", at = @At("HEAD"), cancellable = true)
    private void bsp$release(CallbackInfo callback) {
        if (arrayObjectId == 0 || arrayObjectId > 0 && HandoffTerrainBuffers.releasing()) {
            if (arrayObjectId > 0) {
                HandoffTerrainBuffers.enqueue(vertexBufferId, indexBufferId, arrayObjectId);
            }
            vertexBufferId = -1;
            indexBufferId = -1;
            arrayObjectId = -1;
            callback.cancel();
        }
    }
}
