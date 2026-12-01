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
public final class TerrainBuffers {
    private static final long DELETE_BUDGET_NS = 2_000_000L;
    private static final Deque<BufferHandles> pendingDeletes = new ArrayDeque<>();
    private static boolean creatingSections;
    private static boolean releasingSections;

    private TerrainBuffers() {}

    public static void createSections(Runnable create) {
        creatingSections = true;
        try {
            create.run();
        } finally {
            creatingSections = false;
        }
    }

    public static void releaseSections(Runnable release) {
        releasingSections = true;
        try {
            release.run();
        } finally {
            releasingSections = false;
        }
    }

    public static boolean creatingSections() {
        return creatingSections;
    }

    public static boolean releasingSections() {
        return releasingSections;
    }

    public static void deferDelete(int vertex, int index, int array) {
        pendingDeletes.addLast(new BufferHandles(vertex, index, array));
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        long start = System.nanoTime();
        while (!pendingDeletes.isEmpty() && System.nanoTime() - start < DELETE_BUDGET_NS) {
            pendingDeletes.removeFirst().delete();
        }
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        while (!pendingDeletes.isEmpty()) {
            pendingDeletes.removeFirst().delete();
        }
    }

    private record BufferHandles(int vertex, int index, int array) {
        void delete() {
            RenderSystem.glDeleteBuffers(vertex);
            RenderSystem.glDeleteBuffers(index);
            RenderSystem.glDeleteVertexArrays(array);
        }
    }
}
