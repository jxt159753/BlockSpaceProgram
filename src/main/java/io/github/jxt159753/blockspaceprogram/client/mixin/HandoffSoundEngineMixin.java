package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.google.common.collect.Multimap;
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
    @Shadow @Final private ChannelAccess channelAccess;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow @Final private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow @Final private List<TickableSoundInstance> tickingSounds;
    @Shadow @Final private Map<SoundInstance, Integer> queuedSounds;
    @Shadow @Final private Map<SoundInstance, Integer> soundDeleteTime;
    @Shadow @Final private List<TickableSoundInstance> queuedTickableSounds;

    @Inject(method = "stopAll", at = @At("HEAD"), cancellable = true)
    private void bsp$keepHandoffSounds(CallbackInfo callback) {
        if (!loaded || !ShipSoundClient.isHandoffReset()) {
            return;
        }
        instanceToChannel.entrySet().removeIf(entry -> {
            if (ShipSoundClient.keepDuringHandoff(entry.getKey())) {
                return false;
            }
            var handle = entry.getValue();
            // Release on the audio thread so a pending buffer load cannot start this sound later.
            executor.execute(() -> {
                if (((HandoffChannelAccessAccessor) channelAccess).bsp$channels().remove(handle)) {
                    handle.release();
                }
            });
            return true;
        });
        queuedSounds.keySet().removeIf(sound -> !ShipSoundClient.keepDuringHandoff(sound));
        tickingSounds.removeIf(sound -> !ShipSoundClient.keepDuringHandoff(sound));
        instanceBySource.values().removeIf(sound -> !ShipSoundClient.keepDuringHandoff(sound));
        soundDeleteTime.keySet().removeIf(sound -> !ShipSoundClient.keepDuringHandoff(sound));
        queuedTickableSounds.removeIf(sound -> !ShipSoundClient.keepDuringHandoff(sound));
        callback.cancel();
    }
}
