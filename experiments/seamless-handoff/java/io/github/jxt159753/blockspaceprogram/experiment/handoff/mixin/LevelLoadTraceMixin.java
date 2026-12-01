package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelLoadStatusManager.class)
abstract class LevelLoadTraceMixin {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private LocalPlayer player;
    @Shadow @Final private LevelRenderer levelRenderer;
    @Shadow public abstract boolean levelReady();

    @Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
    private void bsp$chunksStart(CallbackInfo callback) {
        if (HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.note("chunks_start");
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void bsp$sectionsReady(CallbackInfo callback) {
        if (levelReady() && HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.note("vanilla_ready");
            var pos = player.blockPosition();
            if (!level.isOutsideBuildHeight(pos.getY()) && levelRenderer.isSectionCompiled(pos)) {
                HandoffClientTrace.note("section_compiled");
            }
        }
    }
}
