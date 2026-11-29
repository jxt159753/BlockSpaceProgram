package io.github.jxt159753.blockspaceprogram.assembly;

/** Shared atmospheric gain and pitch for ship sounds. */
public final class ShipSoundMix {
    private static final float CABIN_GAIN = 0.30F;
    private static final float CABIN_PITCH = 0.88F;

    private ShipSoundMix() {}

    public static float gain(float density, boolean onboard) {
        float air = Math.clamp(density, 0, 1);
        return onboard ? CABIN_GAIN + (1 - CABIN_GAIN) * air : air;
    }

    public static float pitch(float density, boolean onboard) {
        return onboard ? CABIN_PITCH + (1 - CABIN_PITCH) * Math.clamp(density, 0, 1) : 1;
    }
}
