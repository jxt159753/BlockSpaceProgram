package io.github.jxt159753.blockspaceprogram.client.tint;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteOrder;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/** Reduces a 64x36 grid to 16x9 tiles, then reads the sums through a fenced PBO ring. */
final class GpuMoments {
    static final int SAMPLE_COUNT = 64 * 36;
    private static final int TILE_WIDTH = 16;
    private static final int HEIGHT = 9;
    private static final int GROUPS = ColorFit.MOMENT_COUNT / 4;
    private static final int WIDTH = TILE_WIDTH * GROUPS;
    private static final int BYTES = WIDTH * HEIGHT * 4 * Float.BYTES;

    private final int framebuffer;
    private final int color;
    private final Slot[] slots = new Slot[3];
    private int oldest;
    private int pending;

    GpuMoments() {
        framebuffer = GL30.glGenFramebuffers();
        color = GL30.glGenRenderbuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, color);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_RGBA32F, WIDTH, HEIGHT);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, color);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            GL30.glDeleteRenderbuffers(color);
            GL30.glDeleteFramebuffers(framebuffer);
            throw new IllegalStateException("Incomplete shader-pack tint moments framebuffer");
        }
        for (int i = 0; i < slots.length; i++) {
            int pbo = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, BYTES, GL15.GL_STREAM_READ);
            slots[i] = new Slot(pbo);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
    }

    boolean canSubmit() {
        return pending < slots.length;
    }

    void bind() {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(0, 0, WIDTH, HEIGHT);
    }

    void submit(int generation, long sampledAt) {
        var slot = slots[(oldest + pending) % slots.length];
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, slot.pbo);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_FLOAT, 0L);
        slot.fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        slot.generation = generation;
        slot.sampledAt = sampledAt;
        pending++;
    }

    @Nullable Sample poll(int generation) {
        if (pending == 0) return null;
        long start = System.nanoTime();
        var slot = slots[oldest];
        int status = GL32.glClientWaitSync(slot.fence, 0, 0);
        if (status == GL32.GL_TIMEOUT_EXPIRED) return null;
        GL32.glDeleteSync(slot.fence);
        slot.fence = 0;
        oldest = (oldest + 1) % slots.length;
        pending--;
        if (status == GL32.GL_WAIT_FAILED || slot.generation != generation) return null;

        double[] sums = new double[ColorFit.MOMENT_COUNT];
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, slot.pbo);
        try {
            var mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, BYTES, GL30.GL_MAP_READ_BIT);
            if (mapped == null) return null;
            var values = mapped.order(ByteOrder.nativeOrder()).asFloatBuffer();
            for (int y = 0; y < HEIGHT; y++) {
                for (int group = 0; group < GROUPS; group++) {
                    for (int x = 0; x < TILE_WIDTH; x++) {
                        for (int moment = 0; moment < 4; moment++) {
                            sums[group * 4 + moment] += values.get();
                        }
                    }
                }
            }
            if (!GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER)) return null;
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        }
        long end = System.nanoTime();
        return new Sample(sums, slot.sampledAt, end - start, end - slot.sampledAt);
    }

    void close() {
        for (var slot : slots) {
            if (slot.fence != 0) GL32.glDeleteSync(slot.fence);
            GL15.glDeleteBuffers(slot.pbo);
        }
        GL30.glDeleteRenderbuffers(color);
        GL30.glDeleteFramebuffers(framebuffer);
    }

    record Sample(double[] sums, long sampledAt, long cpuReadNanos, long latencyNanos) {}

    private static final class Slot {
        final int pbo;
        long fence;
        int generation;
        long sampledAt;

        Slot(int pbo) {
            this.pbo = pbo;
        }
    }
}
