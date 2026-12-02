package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.logging.LogUtils;
import java.util.Arrays;
import net.minecraft.world.phys.Vec3;

final class NoseConeMetrics {
    static final boolean ENABLED = Boolean.getBoolean("bsp.noseCones.metrics");
    private static final long WARMUP = 3_000_000_000L;
    private static final long[] FRAMES = new long[Math.clamp(Integer.getInteger("bsp.noseCones.samples", 240), 30, 2400)];
    private static Vec3 camera = Vec3.ZERO;
    private static long moving;
    private static long lastFrame;
    private static int samples;

    private NoseConeMetrics() {}

    static void frame(Vec3 position, int visible) {
        long now = System.nanoTime();
        if (lastFrame == 0 || camera.distanceToSqr(position) > 0.01) {
            camera = position;
            moving = now;
            samples = 0;
        }
        if (now - moving >= WARMUP) {
            FRAMES[samples++] = now - lastFrame;
            if (samples == FRAMES.length) {
                LogUtils.getLogger().info("Nose cone frame intervals: camera={} visible={} nanoseconds={}",
                        camera, visible, Arrays.toString(FRAMES));
                samples = 0;
            }
        }
        lastFrame = now;
    }
}
