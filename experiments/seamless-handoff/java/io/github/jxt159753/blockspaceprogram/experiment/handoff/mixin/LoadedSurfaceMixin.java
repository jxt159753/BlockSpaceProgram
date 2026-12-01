package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.shaders.AbstractUniform;
import io.github.jxt159753.blockspaceprogram.client.HandoffSurface;
import io.github.jxt159753.blockspaceprogram.client.LoadedSurface;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoadedSurface.class)
abstract class LoadedSurfaceMixin {
    @Shadow private static ClientLevel level;
    @Shadow private static int texture;

    @WrapOperation(method = "bind", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/shaders/AbstractUniform;set(FFFF)V"))
    private static void bsp$rememberOverlay(AbstractUniform uniform, float x, float z, float u, float v,
            Operation<Void> original, @Local(argsOnly = true) ResourceLocation dimension,
            @Local(argsOnly = true) double circumference) {
        original.call(uniform, x, z, u, v);
        HandoffSurface.bound(dimension, texture, circumference, x, z, u, v);
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private static void bsp$retainOverlay(LevelEvent.Unload event, CallbackInfo callback) {
        if (texture != 0 && level != null && event.getLevel() == level
                && HandoffSurface.retain(level.dimension().location(), texture)) {
            texture = 0;
        }
        if (event.getLevel() == level) {
            HandoffSurface.endDescent();
        }
    }

    @Inject(method = "sample", at = @At("RETURN"))
    private static void bsp$fadeNewTile(LevelChunk chunk, CallbackInfo callback) {
        HandoffSurface.chunkSampled(chunk.getLevel().dimension().location(), chunk.getPos());
    }
}
