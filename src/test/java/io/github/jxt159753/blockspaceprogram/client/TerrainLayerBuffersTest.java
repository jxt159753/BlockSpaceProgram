package io.github.jxt159753.blockspaceprogram.client;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class TerrainLayerBuffersTest {
    @Test public void releasingAnUnusedSectionSkipsAllocationAndInvalidatesALateUpload() {
        var allocations = new AtomicInteger();
        var layers = section(allocations);
        assertTrue(layers.release().isEmpty());
        assertEquals(0, allocations.get());
        assertTrue(layers.get("solid").get());
        assertTrue(layers.get("cutout").get());
        assertNull(layers.get("unknown"));
        assertEquals(1, allocations.get());
    }

    @Test public void concurrentCompilersKeepTheSameHandlesUntilRelease() throws Exception {
        var allocations = new AtomicInteger();
        var layers = section(allocations);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> {
                start.await();
                return layers.get("solid");
            });
            var second = workers.submit(() -> {
                start.await();
                return layers.get("solid");
            });
            start.countDown();
            var handle = first.get(5, TimeUnit.SECONDS);
            assertSame(handle, second.get(5, TimeUnit.SECONDS));
            assertFalse(handle.get());
            layers.release().forEach(buffer -> buffer.set(true));
            assertTrue(handle.get());
            assertTrue(layers.get("cutout").get());
            assertEquals(1, allocations.get());
        }
    }

    private static TerrainLayerBuffers<String, AtomicBoolean> section(AtomicInteger allocations) {
        return new TerrainLayerBuffers<>(() -> {
            allocations.incrementAndGet();
            return Map.of("solid", new AtomicBoolean(), "cutout", new AtomicBoolean());
        }, buffer -> buffer.set(true));
    }
}
