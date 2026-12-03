package io.github.jxt159753.blockspaceprogram.client;

import com.google.common.collect.ForwardingMap;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The section compiler can request buffers on a worker while the render thread releases the view. */
public final class TerrainLayerBuffers<K, V> extends ForwardingMap<K, V> {
    private final Supplier<Map<K, V>> factory;
    private final Consumer<V> close;
    private volatile Map<K, V> buffers;
    private boolean released;

    TerrainLayerBuffers(Supplier<Map<K, V>> factory, Consumer<V> close) {
        this.factory = factory;
        this.close = close;
    }

    @Override
    protected Map<K, V> delegate() {
        var ready = buffers;
        return ready == null ? initialize() : ready;
    }

    private synchronized Map<K, V> initialize() {
        if (buffers == null) {
            var created = factory.get();
            // A late compile task must hand the dispatcher invalid handles so it discards its mesh.
            if (released) created.values().forEach(close);
            buffers = created;
        }
        return buffers;
    }

    public synchronized Collection<V> release() {
        released = true;
        return buffers == null ? List.of() : buffers.values();
    }
}
