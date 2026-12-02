package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class TerrainBuffers {
    private static final long DELETE_BUDGET_NS = 2_000_000L;
    private static final Deque<BufferHandles> pendingDeletes = new ArrayDeque<>();
    private static @Nullable SectionLayers creatingLayers;
    private static boolean releasingSections;

    private TerrainBuffers() {}

    public static void createSections(Runnable create) {
        var previous = creatingLayers;
        creatingLayers = new SectionLayers(List.copyOf(RenderType.chunkBufferLayers()));
        try {
            create.run();
        } finally {
            creatingLayers = previous;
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
        return creatingLayers != null;
    }

    public static @Nullable List<RenderType> currentLayers() {
        return creatingLayers == null ? null : creatingLayers.types();
    }

    public static @Nullable Map<RenderType, VertexBuffer> newSectionLayers() {
        var layers = creatingLayers;
        return layers == null ? null : new TerrainLayerBuffers<>(layers, VertexBuffer::close);
    }

    // Renderer extensions may assemble this list on demand. Snapshot it on the render thread once per view.
    private record SectionLayers(List<RenderType> types) implements Supplier<Map<RenderType, VertexBuffer>> {
        @Override public Map<RenderType, VertexBuffer> get() {
            var buffers = HashMap.<RenderType, VertexBuffer>newHashMap(types.size());
            for (var layer : types) {
                buffers.put(layer, new DeferredBuffer());
            }
            return buffers;
        }
    }

    /** A worker can construct these Java handles. Their first render-thread bind allocates the GL objects. */
    public static final class DeferredBuffer extends VertexBuffer {
        private DeferredBuffer() {
            super(Usage.STATIC);
        }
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
