package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class RendererResetTraceMixin {
    @Shadow private ClientLevel level;

    @WrapOperation(method = "allChanged", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/ViewArea;releaseAllBuffers()V"))
    private void bsp$measureRelease(ViewArea view, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(view);
        note("release_buffers_ms", start);
    }

    @WrapOperation(method = "allChanged", require = 0, at = @At(value = "NEW", target =
            "(Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;Lnet/minecraft/world/level/Level;ILnet/minecraft/client/renderer/LevelRenderer;)Lnet/minecraft/client/renderer/ViewArea;"))
    private ViewArea bsp$measureAllocate(SectionRenderDispatcher dispatcher, Level level, int distance,
            LevelRenderer renderer, Operation<ViewArea> original) {
        long start = System.nanoTime();
        var view = original.call(dispatcher, level, distance, renderer);
        note("allocate_view_area_ms", start);
        return view;
    }

    @WrapOperation(method = "allChanged", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/SectionOcclusionGraph;waitAndReset(Lnet/minecraft/client/renderer/ViewArea;)V"))
    private void bsp$measureGraph(SectionOcclusionGraph graph, ViewArea view, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(graph, view);
        note("reset_occlusion_ms", start);
    }

    private void note(String name, long start) {
        if (level != null && HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration(name, start);
        }
    }
}
