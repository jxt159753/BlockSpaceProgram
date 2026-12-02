package io.github.jxt159753.blockspaceprogram.client.mixin;

import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = {"dev.ryanhcode.sable.sublevel.render.dispatcher.VanillaSubLevelRenderDispatcher",
        "dev.ryanhcode.sable.sublevel.render.dispatcher.FancySubLevelRenderDispatcher"}, remap = false)
abstract class HandoffPlotVisibilityMixin {
    @ModifyVariable(method = {"renderSectionLayer", "renderAfterSections", "renderBlockEntities"}, at = @At("HEAD"),
            argsOnly = true, ordinal = 0, require = 0, expect = 0)
    private Iterable<?> bsp$hideReplacingPlot(Iterable<?> plots) {
        return LiveShipHandoff.visiblePlots(plots);
    }
}
