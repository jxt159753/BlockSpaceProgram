package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProgressListener;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ShipPlotSaveMixin {
    // Sable 2.0.6 serializes plots before saveLevelData. NeoForge posts LevelEvent.Save afterwards.
    @Inject(method = "save", at = @At("HEAD"))
    private void finishShipRemovals(ProgressListener progress, boolean flush, boolean skipSave, CallbackInfo ci) {
        if (!skipSave && ModList.get().isLoaded("sable")) {
            SableShipFlight.finishDiscardedPlots((ServerLevel) (Object) this);
        }
    }
}
