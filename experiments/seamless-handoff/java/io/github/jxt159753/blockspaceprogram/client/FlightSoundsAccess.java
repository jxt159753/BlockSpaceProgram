package io.github.jxt159753.blockspaceprogram.client;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;

public interface FlightSoundsAccess {
    void bsp$stop(SoundManager sounds);

    // All flight loop entries for other ships are stopped by ShipSoundClient on the next client tick.
    default boolean bsp$owns(SoundInstance sound) {
        return sound.getClass().getName().equals(
                "io.github.jxt159753.blockspaceprogram.client.ShipSoundClient$ShipLoop");
    }

    void bsp$rebase(int sourceTick, int targetTick);
}
