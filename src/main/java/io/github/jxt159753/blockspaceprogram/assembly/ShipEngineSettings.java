package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Live settings keyed by design node and the engine's ordinal within that node. */
public final class ShipEngineSettings {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "EngineSettings";
    private static final Setting DEFAULT = new Setting(true, 100);
    static final ShipEngineSettings EMPTY = new ShipEngineSettings(Map.of());

    private final Map<Key, Setting> overrides;

    private ShipEngineSettings(Map<Key, Setting> overrides) {
        this.overrides = Map.copyOf(overrides);
    }

    public Setting get(int node, int engine) {
        return get(new Key(node, engine));
    }

    Setting get(Key key) {
        return overrides.getOrDefault(key, DEFAULT);
    }

    ShipEngineSettings with(Map<Key, Setting> changes) {
        var next = new HashMap<>(overrides);
        changes.forEach((key, value) -> {
            if (value.equals(DEFAULT)) {
                next.remove(key);
            } else {
                next.put(key, value);
            }
        });
        return next.equals(overrides) ? this : new ShipEngineSettings(next);
    }

    ShipEngineSettings editNode(int node, int[] previous) {
        var next = new HashMap<>(overrides);
        next.keySet().removeIf(key -> key.node() == node);
        for (int i = 0; i < previous.length; i++) {
            var setting = overrides.get(new Key(node, previous[i]));
            if (setting != null) next.put(new Key(node, i), setting);
        }
        return next.isEmpty() ? EMPTY : new ShipEngineSettings(next);
    }

    ShipEngineSettings remap(int[] indices) {
        var next = new HashMap<Key, Setting>();
        overrides.forEach((key, setting) -> {
            int node = indices[key.node()];
            if (node >= 0) {
                next.put(new Key(node, key.engine()), setting);
            }
        });
        return next.isEmpty() ? EMPTY : new ShipEngineSettings(next);
    }

    ShipEngineSettings append(ShipEngineSettings incoming, int nodeOffset) {
        var next = new HashMap<>(overrides);
        incoming.overrides.forEach((key, setting) -> next.put(new Key(nodeOffset + key.node(), key.engine()), setting));
        return next.isEmpty() ? EMPTY : new ShipEngineSettings(next);
    }

    void write(CompoundTag tag) {
        if (overrides.isEmpty()) {
            tag.remove(TAG);
            return;
        }
        int[] entries = new int[overrides.size() * 4];
        int i = 0;
        for (var entry : overrides.entrySet()) {
            entries[i++] = entry.getKey().node();
            entries[i++] = entry.getKey().engine();
            entries[i++] = entry.getValue().enabled() ? 1 : 0;
            entries[i++] = entry.getValue().limit();
        }
        tag.putIntArray(TAG, entries);
    }

    /** Decode a save against its layout, or accept the already validated synced entries. */
    static ShipEngineSettings read(CompoundTag tag, @Nullable ShipDesign design) {
        int[] entries = tag.getIntArray(TAG);
        if (entries.length == 0) {
            return EMPTY;
        }
        var source = design == null ? null : design.sourceNodes();
        int[] indices = source == null ? null : source.indices();
        boolean invalid = entries.length % 4 != 0;
        var next = new HashMap<Key, Setting>();
        for (int i = 0; i + 3 < entries.length; i += 4) {
            int node = entries[i];
            int engine = entries[i + 1];
            int enabled = entries[i + 2];
            int limit = entries[i + 3];
            if (indices != null) {
                node = node >= 0 && node < indices.length ? indices[node] : -1;
            }
            if (node < 0 || engine < 0 || enabled < 0 || enabled > 1 || limit < 0 || limit > 100
                    || design != null && (node >= design.nodes().size() || engine >= design.nodes().get(node).engines().size())) {
                invalid = true;
                continue;
            }
            var setting = new Setting(enabled == 1, limit);
            if (!setting.equals(DEFAULT)) {
                next.put(new Key(node, engine), setting);
            }
        }
        if (invalid) {
            LOGGER.warn("Ignoring invalid ship engine settings");
        }
        return next.isEmpty() ? EMPTY : new ShipEngineSettings(next);
    }

    record Key(int node, int engine) {}

    public record Setting(boolean enabled, int limit) {
        public double opening() {
            return enabled ? limit / 100.0 : 0;
        }
    }
}
