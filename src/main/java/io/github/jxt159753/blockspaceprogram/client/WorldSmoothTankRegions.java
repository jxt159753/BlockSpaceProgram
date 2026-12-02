package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** Tracks the loaded hulls around smooth tanks on the client thread. */
final class WorldSmoothTankRegions {
    private static final Direction[] SIDES = Direction.values();
    private static final long FRAME_BUDGET_NS = 2_000_000;
    private static final int SEARCH_STEP = 128;

    final ClientLevel level;
    private final LongSet loadedChunks = new LongOpenHashSet();
    private final LongLinkedOpenHashSet chunksToCheck = new LongLinkedOpenHashSet();
    private final Long2ObjectMap<LongSet> smoothByChunk = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Region> regionsByCell = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Set<Region>> regionsByChunk = new Long2ObjectOpenHashMap<>();
    private final Set<Region> indexed = new HashSet<>();
    private final LongLinkedOpenHashSet seeds = new LongLinkedOpenHashSet();
    private final Set<Region> visible = new HashSet<>();
    private final Set<Region> removed = new HashSet<>();
    private final Set<Region> added = new HashSet<>();
    private Visibility visibility = Visibility.EMPTY;
    private @Nullable Search search;
    private int limit;
    private boolean checkViewRange;

    WorldSmoothTankRegions(ClientLevel level) {
        this.level = level;
    }

    void chunkChanged(ChunkPos chunk) {
        chunksToCheck.add(chunk.toLong());
    }

    void viewRangeChanged() {
        checkViewRange = true;
    }

    void blockChanged(BlockPos pos, BlockState before, BlockState after) {
        boolean wasSmooth = FuelTankBlock.isSmooth(before);
        boolean isSmooth = FuelTankBlock.isSmooth(after);
        long cell = pos.asLong();
        if (wasSmooth != isSmooth) {
            long chunk = chunkAt(pos);
            if (isSmooth) {
                smoothByChunk.computeIfAbsent(chunk, key -> new LongOpenHashSet()).add(cell);
            } else {
                var marks = smoothByChunk.get(chunk);
                if (marks != null && marks.remove(cell) && marks.isEmpty()) {
                    smoothByChunk.remove(chunk);
                }
            }
        }
        if (limit == 0) {
            return;
        }
        if (search != null && search.checked.contains(cell)) {
            restartSearch();
        }
        invalidate(regionsByCell.get(cell));
        for (var side : SIDES) {
            invalidate(regionsByCell.get(BlockPos.offset(cell, side)));
        }
        if (isSmooth) {
            seeds.add(cell);
        }
    }

    void invalidateAll() {
        for (var region : List.copyOf(indexed)) {
            invalidate(region);
        }
        restartSearch();
        smoothByChunk.values().forEach(seeds::addAll);
    }

    /** Publish the whole replacement together, including every piece of a split hull. */
    LongSet advance(int newLimit) {
        if (limit != newLimit) {
            limit = newLimit;
            invalidateAll();
        }
        if (checkViewRange) {
            // A center or radius change can hide cached chunks without a ChunkEvent.Unload.
            var chunks = loadedChunks.iterator();
            while (chunks.hasNext()) {
                long chunk = chunks.nextLong();
                if (loadedChunk(chunk) == null) {
                    chunksToCheck.add(chunk);
                }
            }
            checkViewRange = false;
        }

        long deadline = System.nanoTime() + FRAME_BUDGET_NS;
        while (!chunksToCheck.isEmpty() && System.nanoTime() < deadline) {
            refreshChunk(chunksToCheck.removeFirstLong());
        }
        if (limit == 0) {
            seeds.clear();
            return publish();
        }
        while (chunksToCheck.isEmpty() && System.nanoTime() < deadline) {
            if (search == null) {
                if (seeds.isEmpty()) {
                    break;
                }
                long seed = seeds.removeFirstLong();
                var marks = smoothByChunk.get(chunkAt(BlockPos.of(seed)));
                if (marks != null && marks.contains(seed) && !regionsByCell.containsKey(seed)) {
                    search = new Search(seed);
                }
            }
            if (search != null && search.scan()) {
                index(search);
                search = null;
            }
        }
        return search == null && seeds.isEmpty() && chunksToCheck.isEmpty() ? publish() : LongSet.of();
    }

    private void refreshChunk(long key) {
        if (search != null && search.chunks.containsKey(key)) {
            restartSearch();
        }
        var dependent = regionsByChunk.get(key);
        if (dependent != null) {
            List.copyOf(dependent).forEach(this::invalidate);
        }
        smoothByChunk.remove(key);
        var chunk = loadedChunk(key);
        if (chunk == null) {
            loadedChunks.remove(key);
            return;
        }
        loadedChunks.add(key);
        var marks = new LongOpenHashSet();
        chunk.findBlocks(FuelTankBlock::isSmooth, (pos, state) -> marks.add(pos.asLong()));
        if (!marks.isEmpty()) {
            smoothByChunk.put(key, marks);
            if (limit > 0) {
                seeds.addAll(marks);
            }
        }
    }

    private void restartSearch() {
        if (search != null) {
            seeds.add(search.seed);
            seeds.addAll(search.tanks);
            search = null;
        }
    }

    private void invalidate(@Nullable Region region) {
        if (region == null || !indexed.remove(region)) {
            return;
        }
        if (!added.remove(region) && !region.shells.isEmpty()) {
            removed.add(region);
        }
        region.cells.forEach((long cell) -> regionsByCell.remove(cell));
        region.chunks.forEach((long chunk) -> {
            var dependents = regionsByChunk.get(chunk);
            dependents.remove(region);
            if (dependents.isEmpty()) {
                regionsByChunk.remove(chunk);
            }
        });
        seeds.addAll(region.tanks);
    }

    private void index(Search result) {
        if (result.tanks.isEmpty()) {
            return;
        }
        var shells = result.incomplete || result.cells.size() > limit ? List.<WorldShell>of()
                : SmoothTankHulls.worldShells(result.blocks).stream().map(WorldShell::new).toList();
        var region = new Region(result.cells, result.tanks, new LongOpenHashSet(result.chunks.keySet()), shells);
        indexed.add(region);
        region.cells.forEach((long cell) -> regionsByCell.put(cell, region));
        region.chunks.forEach((long chunk) -> regionsByChunk.computeIfAbsent(chunk, key -> new HashSet<>()).add(region));
        if (!shells.isEmpty()) {
            added.add(region);
        }
    }

    private LongSet publish() {
        if (removed.isEmpty() && added.isEmpty()) {
            return LongSet.of();
        }
        var edits = new Long2ObjectOpenHashMap<BitSet>();
        removed.forEach(region -> editVisibility(region, edits, false));
        added.forEach(region -> editVisibility(region, edits, true));
        visible.removeAll(removed);
        visible.addAll(added);
        removed.clear();
        added.clear();

        var sections = new Long2ObjectOpenHashMap<>(visibility.sections);
        var rebuild = new LongOpenHashSet();
        for (var entry : edits.long2ObjectEntrySet()) {
            long section = entry.getLongKey();
            var next = entry.getValue();
            var previous = visibility.sections.get(section);
            if (next.equals(previous) || next.isEmpty() && previous == null) {
                continue;
            }
            if (next.isEmpty()) {
                sections.remove(section);
            } else {
                sections.put(section, next);
            }
            var changed = (BitSet) next.clone();
            if (previous != null) {
                changed.xor(previous);
            }
            for (int cell = changed.nextSetBit(0); cell >= 0; cell = changed.nextSetBit(cell + 1)) {
                addRebuildSections(rebuild, section, (short) cell);
            }
        }
        if (!rebuild.isEmpty()) {
            visibility = new Visibility(sections);
        }
        return rebuild;
    }

    private void editVisibility(Region region, Long2ObjectMap<BitSet> edits, boolean hide) {
        for (var shell : region.shells) {
            SmoothTankHulls.forEachCovered(shell.geometry(), pos -> {
                long section = SectionPos.asLong(pos);
                var bits = edits.computeIfAbsent(section, key -> {
                    var existing = visibility.sections.get(key);
                    return existing == null ? new BitSet() : (BitSet) existing.clone();
                });
                bits.set(SectionPos.sectionRelativePos(pos), hide);
            });
        }
    }

    private static void addRebuildSections(LongSet rebuild, long section, short cell) {
        int x = SectionPos.sectionRelativeX(cell), y = SectionPos.sectionRelativeY(cell);
        int z = SectionPos.sectionRelativeZ(cell);
        // Connected tank models also query the footprints of their vertical neighbors.
        for (int sx = (x - 2) >> 4; sx <= (x + 2) >> 4; sx++) {
            for (int sy = (y - 2) >> 4; sy <= (y + 2) >> 4; sy++) {
                for (int sz = (z - 2) >> 4; sz <= (z + 2) >> 4; sz++) {
                    rebuild.add(SectionPos.asLong(SectionPos.x(section) + sx, SectionPos.y(section) + sy,
                            SectionPos.z(section) + sz));
                }
            }
        }
    }

    Iterable<Region> visibleRegions() {
        return visible;
    }

    Visibility visibility() {
        return visibility;
    }

    private static long chunkAt(BlockPos pos) {
        return ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private @Nullable LevelChunk loadedChunk(long chunk) {
        return level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
    }

    private final class Search {
        private final long seed;
        private final LongSet checked = new LongOpenHashSet();
        private final LongSet cells = new LongOpenHashSet();
        private final LongSet tanks = new LongOpenHashSet();
        private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
        private final Long2ObjectMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private boolean incomplete;

        private Search(long seed) {
            this.seed = seed;
            checked.add(seed);
            pending.enqueue(seed);
        }

        private boolean scan() {
            for (int step = 0; step < SEARCH_STEP && !pending.isEmpty(); step++) {
                long cell = pending.dequeueLong();
                cursor.set(cell);
                if (!level.isInWorldBounds(cursor)) {
                    continue;
                }
                long key = chunkAt(cursor);
                var chunk = chunks.get(key);
                if (chunk == null && !chunks.containsKey(key)) {
                    chunk = loadedChunk(key);
                    chunks.put(key, chunk);
                }
                if (chunk == null) {
                    incomplete = true;
                    continue;
                }
                var state = chunk.getBlockState(cursor);
                if (!SmoothTankHulls.isHullBlock(level, cursor, state)) {
                    continue;
                }
                invalidate(regionsByCell.get(cell));
                cells.add(cell);
                if (FuelTankBlock.isSmooth(state)) {
                    tanks.add(cell);
                    seeds.remove(cell);
                }
                if (cells.size() <= limit) {
                    blocks.put(cursor.immutable(), state);
                }
                // Keep indexing an oversized region so removing a bridge can make either side eligible.
                for (var side : SIDES) {
                    long next = BlockPos.offset(cell, side);
                    if (checked.add(next)) {
                        pending.enqueue(next);
                    }
                }
            }
            return pending.isEmpty();
        }
    }

    static final class Region {
        private final LongSet cells;
        private final LongSet tanks;
        private final LongSet chunks;
        final List<WorldShell> shells;

        private Region(LongSet cells, LongSet tanks, LongSet chunks, List<WorldShell> shells) {
            this.cells = cells;
            this.tanks = tanks;
            this.chunks = chunks;
            this.shells = shells;
        }
    }

    record WorldShell(Shell geometry, AABB bounds, List<BlockPos> lightSamples) {
        private WorldShell(Shell geometry) {
            this(geometry, bounds(geometry), lightSamples(geometry));
        }

        private static AABB bounds(Shell shell) {
            var axis = shell.axis();
            double radius = shell.profile().rings().stream().mapToDouble(ring -> ring.radius()).max().orElseThrow();
            return new AABB(axis.x() - radius, shell.baseY(), axis.z() - radius,
                    axis.x() + radius, shell.baseY() + shell.profile().height(), axis.z() + radius);
        }

        private static List<BlockPos> lightSamples(Shell shell) {
            var layer = shell.layers().get(shell.layers().size() / 2);
            var center = BlockPos.containing(shell.axis().x(), layer.y(), shell.axis().z());
            return List.of(
                    new BlockPos(center.getX(), shell.layers().getLast().y() + 1, center.getZ()),
                    new BlockPos(layer.minX() - 1, layer.y(), center.getZ()),
                    new BlockPos(layer.minX() + layer.size(), layer.y(), center.getZ()),
                    new BlockPos(center.getX(), layer.y(), layer.minZ() - 1),
                    new BlockPos(center.getX(), layer.y(), layer.minZ() + layer.size()));
        }

        int light(ClientLevel level) {
            // A staged neighbor can cover the cap while the wall is still out in the daylight.
            int block = 0;
            int sky = 0;
            for (var pos : lightSamples) {
                int light = LevelRenderer.getLightColor(level, pos);
                block = Math.max(block, LightTexture.block(light));
                sky = Math.max(sky, LightTexture.sky(light));
            }
            return LightTexture.pack(block, sky);
        }
    }

    /** The map and its bit sets are owned by this snapshot after publication. */
    static final class Visibility {
        static final Visibility EMPTY = new Visibility(new Long2ObjectOpenHashMap<>());
        private final Long2ObjectMap<BitSet> sections;

        private Visibility(Long2ObjectMap<BitSet> sections) {
            this.sections = sections;
        }

        boolean hides(BlockPos pos, BlockState state) {
            if (sections.isEmpty() || !FuelTankBlock.isSmooth(state)) {
                return false;
            }
            var bits = sections.get(SectionPos.asLong(pos));
            return bits != null && bits.get(SectionPos.sectionRelativePos(pos));
        }
    }
}
