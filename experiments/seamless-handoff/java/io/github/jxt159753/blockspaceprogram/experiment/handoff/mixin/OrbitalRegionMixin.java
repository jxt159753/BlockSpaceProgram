package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment.RegionView;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffServerTrace;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion$Region")
abstract class OrbitalRegionMixin {
    @Shadow private Vec3 origin;
    @Shadow private Orbit reference;

    @Inject(method = "entryFrame", at = @At("HEAD"))
    private void bsp$previewView(OrbitalSavedData data, Orbit orbit, CallbackInfoReturnable<?> callback) {
        HandoffServerTrace.setEntryView(new RegionView(origin, reference == null ? orbit : reference));
    }
}
