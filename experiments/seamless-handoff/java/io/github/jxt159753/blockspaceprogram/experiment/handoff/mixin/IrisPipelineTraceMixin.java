package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.PipelineManager", remap = false)
abstract class IrisPipelineTraceMixin {
    @Unique private long bsp$prepareStarted;
    @Unique private long bsp$destroyStarted;

    @Inject(method = "preparePipeline", at = @At("HEAD"), require = 0)
    private void bsp$preparing(CallbackInfoReturnable<?> callback) {
        bsp$prepareStarted = System.nanoTime();
    }

    @Inject(method = "preparePipeline", at = @At("RETURN"), require = 0)
    private void bsp$prepared(CallbackInfoReturnable<?> callback) {
        HandoffClientTrace.duration("iris_prepare_ms", bsp$prepareStarted);
    }

    @Inject(method = "destroyPipeline", at = @At("HEAD"), require = 0)
    private void bsp$destroying(CallbackInfo callback) {
        bsp$destroyStarted = System.nanoTime();
    }

    @Inject(method = "destroyPipeline", at = @At("RETURN"), require = 0)
    private void bsp$destroyed(CallbackInfo callback) {
        HandoffClientTrace.duration("iris_destroy_ms", bsp$destroyStarted);
    }
}
