package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.github.jxt159753.blockspaceprogram.client.TerrainBuffers;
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
            "Lcom/mojang/blaze3d/systems/RenderSystem;assertOnRenderThread()V"))
    private void bsp$checkBufferThread(Operation<Void> original) {
        if (!((Object) this instanceof TerrainBuffers.DeferredBuffer)) original.call();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenBuffers()I"))
    private int bsp$deferBufferAllocation(Operation<Integer> original) {
        return (Object) this instanceof TerrainBuffers.DeferredBuffer || TerrainBuffers.creatingSections() ? 0 : original.call();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/platform/GlStateManager;_glGenVertexArrays()I"))
    private int bsp$deferArrayAllocation(Operation<Integer> original) {
        return (Object) this instanceof TerrainBuffers.DeferredBuffer || TerrainBuffers.creatingSections() ? 0 : original.call();
    }

    @Inject(method = "bind", at = @At("HEAD"))
    private void bsp$allocateForFirstUpload(CallbackInfo callback) {
        // The section dispatcher binds a layer before uploading it. Only uploaded layers are drawn.
        // Zero marks a deferred allocation. Vanilla's -1 continues to mean closed.
        if (arrayObjectId == 0) {
            RenderSystem.assertOnRenderThread();
            vertexBufferId = GlStateManager._glGenBuffers();
            indexBufferId = GlStateManager._glGenBuffers();
            arrayObjectId = GlStateManager._glGenVertexArrays();
        }
    }

    @Inject(method = "close", at = @At("HEAD"), cancellable = true)
    private void bsp$closeTerrainBuffers(CallbackInfo callback) {
        if (arrayObjectId == 0 || arrayObjectId > 0 && TerrainBuffers.releasingSections()) {
            if (arrayObjectId > 0) {
                TerrainBuffers.deferDelete(vertexBufferId, indexBufferId, arrayObjectId);
            }
            // Invalidate immediately so outstanding uploads discard their data.
            vertexBufferId = -1;
            indexBufferId = -1;
            arrayObjectId = -1;
            callback.cancel();
        }
    }
}
