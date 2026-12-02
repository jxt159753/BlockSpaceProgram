package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.client.TerrainBuffers;
import io.github.jxt159753.blockspaceprogram.client.TerrainLayerBuffers;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collector;
import java.util.stream.Stream;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RenderSection.class)
abstract class TerrainRenderSectionMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/RenderType;chunkBufferLayers()Ljava/util/List;"))
    private List<RenderType> bsp$viewLayers(Operation<List<RenderType>> original) {
        var layers = TerrainBuffers.currentLayers();
        return layers == null ? original.call() : layers;
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Ljava/util/stream/Stream;collect(Ljava/util/stream/Collector;)Ljava/lang/Object;"))
    private Object bsp$deferLayerBuffers(Stream<?> layers, Collector<?, ?, ?> collector, Operation<Object> original) {
        var deferred = TerrainBuffers.newSectionLayers();
        return deferred == null ? original.call(layers, collector) : deferred;
    }

    @WrapOperation(method = "releaseBuffers", at = @At(value = "INVOKE", target =
            "Ljava/util/Map;values()Ljava/util/Collection;"))
    private Collection<?> bsp$releaseUsedLayers(Map<?, ?> layers, Operation<Collection<?>> original) {
        return layers instanceof TerrainLayerBuffers<?, ?> deferred ? deferred.release() : original.call(layers);
    }
}
