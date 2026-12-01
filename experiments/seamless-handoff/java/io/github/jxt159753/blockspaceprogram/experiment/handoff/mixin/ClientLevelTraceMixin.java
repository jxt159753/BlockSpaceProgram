package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import java.io.File;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.server.Services;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class ClientLevelTraceMixin {
    @WrapMethod(method = "setLevel")
    private void bsp$measureSetLevel(ClientLevel level, ReceivingLevelScreen.Reason reason, Operation<Void> original) {
        HandoffClientTrace.beforeLevelChange(level);
        long start = System.nanoTime();
        original.call(level, reason);
        if (HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("set_level_ms", start);
            HandoffClientTrace.note("level_set");
        }
    }

    @WrapOperation(method = "updateLevelInEngines", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"))
    private void bsp$measureRenderer(LevelRenderer renderer, ClientLevel level, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(renderer, level);
        if (level != null && HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("level_renderer_ms", start);
        }
    }

    @WrapOperation(method = "setLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/Services;create(Lcom/mojang/authlib/yggdrasil/YggdrasilAuthenticationService;Ljava/io/File;)Lnet/minecraft/server/Services;"))
    private Services bsp$measureServices(YggdrasilAuthenticationService auth, File directory, Operation<Services> original,
            @Local(argsOnly = true) ClientLevel level) {
        long start = System.nanoTime();
        var services = original.call(auth, directory);
        if (HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("services_ms", start);
        }
        return services;
    }

}
