package io.github.jxt159753.blockspaceprogram.assembly;

/** Shared gain and pitch for ship sounds. */
public final class ShipSoundMix {
    private static final float CABIN_GAIN = 0.30F;
    private static final float CABIN_PITCH = 0.88F;
    private static final float MIN_ONBOARD_ENGINE_GAIN = 0.35F;

    private ShipSoundMix() {}

    public static float gain(float density, boolean onboard) {
        float air = Math.clamp(density, 0, 1);
        return onboard ? CABIN_GAIN + (1 - CABIN_GAIN) * air : air;
    }

    public static float pitch(float density, boolean onboard) {
        return onboard ? CABIN_PITCH + (1 - CABIN_PITCH) * Math.clamp(density, 0, 1) : 1;
    }

    /** Mixes the cabin floor into the distance-attenuated gain of a firing engine. */
    public static float onboardEngineGain(float attenuatedGain) {
        return MIN_ONBOARD_ENGINE_GAIN + (1 - MIN_ONBOARD_ENGINE_GAIN) * attenuatedGain;
    }
}
