package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.HashMap;
import java.util.Map;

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

    /** Smooth a loop at 20 Hz. Reach actual silence so the channel can be released. */
    public static float loopVolume(float current, float target) {
        float next = current + (target - current) * 0.55F;
        return Math.abs(target - next) < 0.008F ? target : next;
    }

    /** Coalesce a burst only for listeners who actually received the sound. */
    static final class OneShots<T> {
        private record Cue<T>(int listener, T event) {}

        private final Map<Cue<T>, Long> expires = new HashMap<>();
        private long lastTick = Long.MIN_VALUE;

        boolean first(int listener, T event, long tick, int quietTicks) {
            if (tick != lastTick) {
                expires.values().removeIf(until -> until <= tick);
                lastTick = tick;
            }
            return expires.put(new Cue<>(listener, event), tick + quietTicks) == null;
        }
    }
}
