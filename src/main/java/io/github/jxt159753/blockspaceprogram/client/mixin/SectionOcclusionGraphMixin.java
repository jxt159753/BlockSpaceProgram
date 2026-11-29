package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.client.OcclusionCamera;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphMixin {
    @Shadow private ViewArea viewArea;

    @ModifyVariable(method = "scheduleFullUpdate", at = @At("HEAD"), argsOnly = true)
    private Camera bsp$snapshotGraphOrigin(Camera camera, @Local(argsOnly = true) Vec3 position) {
        // Both the seed queue and traversal must see the same world-space origin. The live
        // camera can already be on another frame or temporarily in a sub-level on the worker.
        return viewArea.getLevelHeightAccessor() instanceof ClientLevel level && PlanetSkyClient.aboveSurface(level, position.y)
                ? new OcclusionCamera(position) : camera;
    }

    @WrapOperation(method = "runUpdates", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getCompiled()Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$CompiledSection;"))
    private CompiledSection bsp$visibilityThroughAir(RenderSection section, Operation<CompiledSection> getCompiled,
                                                      @Local(argsOnly = true) Vec3 cameraPosition) {
        var compiled = getCompiled.call(section);
        if (compiled == CompiledSection.UNCOMPILED && viewArea.getLevelHeightAccessor() instanceof ClientLevel level
                && PlanetSkyClient.aboveSurface(level, cameraPosition.y)) {
            // A newly entered air section can still be waiting for its first mesh. Vanilla's
            // UNCOMPILED visibility blocks all six faces, hiding even terrain that is already drawn.
            var origin = section.getOrigin();
            var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(origin.getX()),
                    SectionPos.blockToSectionCoord(origin.getZ()));
            if (chunk != null && chunk.getSection(level.getSectionIndex(origin.getY())).hasOnlyAir()) {
                return CompiledSection.EMPTY;
            }
        }
        return compiled;
    }

    @ModifyArg(method = "getRelativeFrom", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;abs(I)I"))
    private int bsp$includeGroundBelowCamera(int cameraMinusSectionY, @Local(argsOnly = true) BlockPos cameraSection) {
        if (cameraMinusSectionY > viewArea.getViewDistance() * 16
                && viewArea.getLevelHeightAccessor() instanceof ClientLevel level
                && PlanetSkyClient.aboveSurface(level, cameraSection.getY())) {
            // The projection's far plane is four times the horizontal view distance.
            return cameraMinusSectionY / 4;
        }
        return cameraMinusSectionY;
    }
}
