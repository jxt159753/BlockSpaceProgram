package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import java.util.Deque;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class HandoffTerrainBuffers {
    private static final long DELETE_BUDGET_NS = 2_000_000L;
    private static final Deque<Buffer> deleted = new ArrayDeque<>();
    private static boolean creating;
    private static boolean releasing;

    private HandoffTerrainBuffers() {}

    public static void createSections(Runnable create) {
        creating = true;
        try {
            create.run();
        } finally {
            creating = false;
        }
    }

    public static void releaseSections(Runnable release) {
        releasing = true;
        try {
            release.run();
        } finally {
            releasing = false;
        }
    }

    public static boolean creating() {
        return creating && RenderSystem.isOnRenderThread();
    }

    public static boolean releasing() {
        return releasing;
    }

    public static void enqueue(int vertex, int index, int array) {
        deleted.addLast(new Buffer(vertex, index, array));
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        long stop = System.nanoTime() + DELETE_BUDGET_NS;
        while (!deleted.isEmpty() && System.nanoTime() < stop) {
            deleted.removeFirst().delete();
        }
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        while (!deleted.isEmpty()) {
            deleted.removeFirst().delete();
        }
    }

    private record Buffer(int vertex, int index, int array) {
        void delete() {
            RenderSystem.glDeleteBuffers(vertex);
            RenderSystem.glDeleteBuffers(index);
            RenderSystem.glDeleteVertexArrays(array);
        }
    }
}
