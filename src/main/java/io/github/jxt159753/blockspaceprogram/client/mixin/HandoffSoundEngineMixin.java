package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.google.common.collect.Multimap;
import com.mojang.blaze3d.audio.Channel;
import io.github.jxt159753.blockspaceprogram.client.ShipSoundClient;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class HandoffSoundEngineMixin {
    @Shadow private boolean loaded;
    @Shadow @Final private SoundEngineExecutor executor;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow @Final private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow @Final private List<TickableSoundInstance> tickingSounds;
    @Shadow @Final private Map<SoundInstance, Integer> queuedSounds;
    @Shadow @Final private Map<SoundInstance, Integer> soundDeleteTime;
    @Shadow @Final private List<TickableSoundInstance> queuedTickableSounds;

    @Inject(method = "stopAll", at = @At("HEAD"), cancellable = true)
    private void bsp$keepFlightChannels(CallbackInfo callback) {
        if (!loaded || !ShipSoundClient.isHandoffReset()) {
            return;
        }
        executor.flush();
        instanceToChannel.entrySet().removeIf(entry -> {
            if (ShipSoundClient.keepLoop(entry.getKey())) {
                return false;
            }
            // ChannelAccess releases stopped sources on its next audio tick.
            entry.getValue().execute(Channel::stop);
            return true;
        });
        queuedSounds.keySet().removeIf(sound -> !ShipSoundClient.keepLoop(sound));
        tickingSounds.removeIf(sound -> !ShipSoundClient.keepLoop(sound));
        instanceBySource.values().removeIf(sound -> !ShipSoundClient.keepLoop(sound));
        soundDeleteTime.keySet().removeIf(sound -> !ShipSoundClient.keepLoop(sound));
        queuedTickableSounds.removeIf(sound -> !ShipSoundClient.keepLoop(sound));
        callback.cancel();
    }
}
