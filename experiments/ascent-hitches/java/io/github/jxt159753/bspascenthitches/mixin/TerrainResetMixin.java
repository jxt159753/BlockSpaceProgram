package io.github.jxt159753.bspascenthitches.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.bspascenthitches.TerrainReset;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
abstract class TerrainResetMixin {
    @Shadow @Final protected Level level;
    @Shadow protected int sectionGridSizeX;
    @Shadow protected int sectionGridSizeY;
    @Shadow protected int sectionGridSizeZ;
    @Shadow public SectionRenderDispatcher.RenderSection[] sections;

    @WrapMethod(method = "createSections")
    private void ascentHitches$create(SectionRenderDispatcher dispatcher, Operation<Void> original) {
        TerrainReset.measure("create", level, sectionGridSizeX * sectionGridSizeY * sectionGridSizeZ,
                () -> original.call(dispatcher));
    }

    @WrapMethod(method = "releaseAllBuffers")
    private void ascentHitches$release(Operation<Void> original) {
        TerrainReset.measure("release", level, sections == null ? 0 : sections.length, original::call);
    }
}
