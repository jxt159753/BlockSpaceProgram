package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.client.HandoffTerrainBuffers;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ViewArea.class)
abstract class TerrainViewAreaMixin {
    @WrapMethod(method = "createSections")
    private void bsp$lazyTerrainBuffers(SectionRenderDispatcher dispatcher, Operation<Void> original) {
        if (HandoffExperiment.LIVE) {
            HandoffTerrainBuffers.createSections(() -> original.call(dispatcher));
        } else {
            original.call(dispatcher);
        }
    }

    @WrapMethod(method = "releaseAllBuffers")
    private void bsp$deferHandoffDeletes(Operation<Void> original) {
        if (LiveHandoff.replacingRenderer()) {
            HandoffTerrainBuffers.releaseSections(original::call);
        } else {
            original.call();
        }
    }
}
