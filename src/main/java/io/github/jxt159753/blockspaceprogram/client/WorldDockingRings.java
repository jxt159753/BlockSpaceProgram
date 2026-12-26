package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.IrisHatchModel.Frame;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.Piece;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Publish a consistent layout to chunk worker threads, even for rings spanning sections. */
final class WorldDockingRings {
    private final Map<BlockPos, BlockState> markers = new HashMap<>();
    private final Map<Long, Set<BlockPos>> byChunk = new HashMap<>();
    private volatile Map<BlockPos, Piece> pieces = Map.of();
    private volatile Map<BlockPos, Frame> frames = Map.of();
    private boolean dirty;

    @Nullable Frame frame(BlockPos pos) {
        return frames.get(pos);
    }

    @Nullable Piece at(BlockPos pos) {
        return pieces.get(pos);
    }

    void changed(BlockPos pos, BlockState state) {
        long key = ChunkPos.asLong(pos);
        if (state.getBlock() instanceof DockingInterfaceBlock) {
            byChunk.computeIfAbsent(key, ignored -> new HashSet<>()).add(pos.immutable());
            // Opening the door moves the blades without changing the frame or surrounding ring.
            var geometry = DockingInterfaceBlock.isHatch(state)
                    ? state.setValue(DockingInterfaceBlock.MODE, DockingInterfaceBlock.Mode.CLOSED) : state;
            dirty |= markers.put(pos.immutable(), geometry) != geometry;
        } else if (markers.remove(pos) != null) {
            var cells = byChunk.get(key);
            cells.remove(pos);
            if (cells.isEmpty()) byChunk.remove(key);
            dirty = true;
        }
    }

    void forget(long chunk) {
        var cells = byChunk.remove(chunk);
        if (cells != null) {
            cells.forEach(markers::remove);
            dirty = true;
        }
    }

    void publish(LevelRenderer renderer) {
        if (!dirty) return;
        dirty = false;
        var before = pieces;
        var oldFrames = frames;
        var next = new HashMap<BlockPos, Frame>();
        markers.forEach((pos, state) -> {
            if (DockingInterfaceBlock.isHatch(state)) next.put(pos, Frame.at(markers::get, pos, state));
        });
        frames = Map.copyOf(next);
        pieces = DockingInterfaceBlock.profiles(markers);
        var changed = new HashSet<>(before.keySet());
        changed.addAll(pieces.keySet());
        changed.addAll(oldFrames.keySet());
        changed.addAll(frames.keySet());
        changed.stream().filter(pos -> !Objects.equals(before.get(pos), pieces.get(pos))
                        || !Objects.equals(oldFrames.get(pos), frames.get(pos)))
                .map(SectionPos::of).distinct().forEach(section -> renderer.setSectionDirty(section.x(), section.y(), section.z()));
    }
}
