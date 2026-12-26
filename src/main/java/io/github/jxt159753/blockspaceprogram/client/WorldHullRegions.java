package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.NoseConeAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Match;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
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

/** Tracks loaded hulls around world shells on the client thread. */
final class WorldHullRegions {
    private static final Direction[] SIDES = Direction.values();
    private static final long FRAME_BUDGET_NS = 2_000_000;
    private static final int SEARCH_STEP = 128;

    final ClientLevel level;
    final WorldNoseCones noses;
    final WorldFairings fairings;
    private final LongSet loadedChunks = new LongOpenHashSet();
    private final LongLinkedOpenHashSet chunksToCheck = new LongLinkedOpenHashSet();
    private final Long2ObjectMap<LongSet> smoothByChunk = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LongSet> nosesByChunk = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Region> regionsByCell = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Set<Region>> regionsByChunk = new Long2ObjectOpenHashMap<>();
    private final Set<Region> indexed = new HashSet<>();
    private final LongLinkedOpenHashSet seeds = new LongLinkedOpenHashSet();
    private final Set<Region> visible = new HashSet<>();
    private final Set<Region> removed = new HashSet<>();
    private final Set<Region> added = new HashSet<>();
    private final Long2IntMap publishedCuts = new Long2IntOpenHashMap();
    private final LongSet changedCells = new LongOpenHashSet();
    private final LongSet changedChunks = new LongOpenHashSet();
    private Visibility visibility = Visibility.EMPTY;
    private @Nullable Search search;
    private int limit;
    private boolean smoothTanks;
    private boolean fitNoses;
    private boolean allNoseFitsDirty;
    private boolean checkViewRange;

    WorldHullRegions(ClientLevel level) {
        this.level = level;
        noses = new WorldNoseCones(level);
        fairings = new WorldFairings(level);
    }

    void chunkChanged(ChunkPos chunk) {
        chunksToCheck.add(chunk.toLong());
    }

    void viewRangeChanged() {
        checkViewRange = true;
    }

    void blockChanged(BlockPos pos, BlockState before, BlockState after) {
        fairings.blockChanged(pos);
        if (before.getBlock() instanceof FairingBaseBlock || after.getBlock() instanceof FairingBaseBlock) {
            fairings.track(pos.immutable(), after.getBlock() instanceof FairingBaseBlock
                    && !ShipAssemblerItem.isHullEditLocked(level, pos));
        }
        boolean wasSmooth = FuelTankBlock.isSmooth(before);
        boolean isSmooth = FuelTankBlock.isSmooth(after);
        boolean wasNose = NoseConeBlock.isVisible(before);
        boolean isNose = NoseConeBlock.isVisible(after);
        long cell = pos.asLong();
        long chunk = chunkAt(pos);
        if (wasSmooth != isSmooth) {
            updateMark(smoothByChunk, chunk, cell, isSmooth);
        }
        if (wasNose || isNose) {
            updateMark(nosesByChunk, chunk, cell, isNose);
            noses.track(cell, after);
            if (wasNose && isNose) {
                return; // Paint and style do not change the supporting layer or its cuts.
            }
        }
        if (limit == 0) {
            return;
        }
        if (fitNoses && (wasNose != isNose || before.getBlock() != after.getBlock()
                || SmoothTankHulls.isHullBlock(level, pos, before) != SmoothTankHulls.isHullBlock(level, pos, after)
                || separationNormal(before) != separationNormal(after))) {
            changedCells.add(cell);
        }
        if (search != null && search.checked.contains(cell)) {
            restartSearch();
        }
        invalidate(regionsByCell.get(cell));
        for (var side : SIDES) {
            invalidate(regionsByCell.get(BlockPos.offset(cell, side)));
        }
        if (smoothTanks && isSmooth || fitNoses && isNose) {
            seeds.add(cell);
        }
    }

    private static void updateMark(Long2ObjectMap<LongSet> byChunk, long chunk, long cell, boolean present) {
        if (present) {
            byChunk.computeIfAbsent(chunk, key -> new LongOpenHashSet()).add(cell);
            return;
        }
        var marks = byChunk.get(chunk);
        if (marks != null && marks.remove(cell) && marks.isEmpty()) {
            byChunk.remove(chunk);
        }
    }

    void invalidateAll() {
        for (var region : List.copyOf(indexed)) {
            invalidate(region);
        }
        restartSearch();
        if (smoothTanks) {
            smoothByChunk.values().forEach(seeds::addAll);
        }
        if (fitNoses) {
            allNoseFitsDirty = true;
            nosesByChunk.values().forEach(seeds::addAll);
        }
    }

    /** Publish the whole replacement together, including every piece of a split hull. */
    LongSet advance(int newLimit, boolean newSmoothTanks, boolean newFitNoses) {
        if (limit != newLimit || smoothTanks != newSmoothTanks || fitNoses != newFitNoses) {
            limit = newLimit;
            smoothTanks = newSmoothTanks;
            fitNoses = newFitNoses;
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
        fairings.advance(deadline);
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
                long chunk = chunkAt(BlockPos.of(seed));
                if (isSeed(chunk, seed) && !regionsByCell.containsKey(seed)) {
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

    private boolean isSeed(long chunk, long cell) {
        return (smoothTanks && smoothByChunk.getOrDefault(chunk, LongSet.of()).contains(cell))
                || (fitNoses && nosesByChunk.getOrDefault(chunk, LongSet.of()).contains(cell));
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
        var previousNoses = nosesByChunk.remove(key);
        var chunk = loadedChunk(key);
        if (fitNoses) {
            changedChunks.add(key);
        }
        if (chunk == null) {
            loadedChunks.remove(key);
            fairings.chunkChanged(key, null);
            if (previousNoses != null) {
                previousNoses.forEach(noses::untrack);
            }
            return;
        }
        loadedChunks.add(key);
        var marks = new LongOpenHashSet();
        var noseMarks = new LongOpenHashSet();
        var bases = new LongOpenHashSet();
        chunk.findBlocks(state -> FuelTankBlock.isSmooth(state) || NoseConeBlock.isVisible(state)
                || state.getBlock() instanceof FairingBaseBlock, (pos, state) -> {
            long cell = pos.asLong();
            if (state.getBlock() instanceof FairingBaseBlock) {
                if (!ShipAssemblerItem.isHullEditLocked(level, pos)) {
                    bases.add(cell);
                }
            } else if (NoseConeBlock.isVisible(state)) {
                noseMarks.add(cell);
                noses.track(cell, state);
            } else {
                marks.add(cell);
            }
        });
        fairings.chunkChanged(key, bases);
        if (previousNoses != null) {
            previousNoses.forEach((long cell) -> {
                if (!noseMarks.contains(cell)) {
                    noses.untrack(cell);
                }
            });
        }
        if (!marks.isEmpty()) {
            smoothByChunk.put(key, marks);
            if (smoothTanks) {
                seeds.addAll(marks);
            }
        }
        if (!noseMarks.isEmpty()) {
            nosesByChunk.put(key, noseMarks);
            if (fitNoses) {
                seeds.addAll(noseMarks);
            }
        }
    }

    private void restartSearch() {
        if (search != null) {
            seeds.add(search.seed);
            seeds.addAll(search.tanks);
            seeds.addAll(search.noseMarkers);
            search = null;
        }
    }

    private void invalidate(@Nullable Region region) {
        if (region == null || !indexed.remove(region)) {
            return;
        }
        if (!added.remove(region) && region.hasShells()) {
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
        seeds.addAll(region.noseMarkers);
    }

    private void index(Search result) {
        if (result.tanks.isEmpty() && result.noseMarkers.isEmpty()) {
            return;
        }
        boolean complete = !result.incomplete && result.cells.size() <= limit;
        var shells = !complete || result.tanks.isEmpty() ? List.<WorldShell>of()
                : SmoothTankHulls.worldShells(result.blocks).stream().map(WorldShell::new).toList();
        var region = new Region(result.cells, result.tanks, result.noseMarkers, new LongOpenHashSet(result.chunks.keySet()), shells);
        if (complete && !result.noseMarkers.isEmpty()) {
            fitNoses(result.blocks, region);
        }
        indexed.add(region);
        region.cells.forEach((long cell) -> regionsByCell.put(cell, region));
        region.chunks.forEach((long chunk) -> regionsByChunk.computeIfAbsent(chunk, key -> new HashSet<>()).add(region));
        if (region.hasShells()) {
            added.add(region);
        }
    }

    private void fitNoses(Map<BlockPos, BlockState> structure, Region region) {
        var cutFaces = HullAssembly.noseConeCuts(structure);
        var cuts = new Long2IntOpenHashMap();
        for (var cut : cutFaces) {
            cuts.merge(cut.block().asLong(), 1 << cut.normal().ordinal(), (a, b) -> a | b);
        }
        region.noseCuts = cuts;
        var edits = new LongOpenHashSet(changedCells);
        // A cut can propagate into the support layer from a change several layers below it.
        if (!publishedCuts.isEmpty() || !cuts.isEmpty()) {
            region.cells.forEach((long cell) -> {
                if (cuts.get(cell) != publishedCuts.get(cell)) {
                    edits.add(cell);
                }
            });
        }
        var targets = new HashSet<BlockPos>();
        region.noseMarkers.forEach((long marker) -> {
            var previous = noses.match(marker);
            if (previous == null || allNoseFitsDirty || touchesEdit(previous, edits)) {
                targets.add(BlockPos.of(marker));
            } else {
                region.noseFits.put(marker, previous);
            }
        });
        NoseConeAssembly.fit(structure, targets, cutFaces).forEach((pos, match) -> region.noseFits.put(pos.asLong(), match));
    }

    private boolean touchesEdit(Match match, LongSet edits) {
        if (changedChunks.isEmpty() && edits.isEmpty()) {
            return false;
        }
        for (var cell : match.dependencies()) {
            if (edits.contains(BlockPos.asLong(cell.x(), cell.y(), cell.z()))
                    || changedChunks.contains(ChunkPos.asLong(cell.x() >> 4, cell.z() >> 4))) {
                return true;
            }
        }
        return false;
    }

    private LongSet publish() {
        changedCells.clear();
        changedChunks.clear();
        allNoseFitsDirty = false;
        if (removed.isEmpty() && added.isEmpty()) {
            return LongSet.of();
        }
        var edits = new Long2ObjectOpenHashMap<BitSet>();
        removed.forEach(region -> editVisibility(region, edits, false));
        added.forEach(region -> editVisibility(region, edits, true));
        for (var region : removed) {
            region.noseCuts.keySet().forEach((long cell) -> publishedCuts.remove(cell));
            region.noseFits.keySet().forEach((long marker) -> {
                var replacement = regionsByCell.get(marker);
                if (replacement == null || !replacement.noseFits.containsKey(marker)) {
                    noses.setMatch(marker, null);
                }
            });
        }
        for (var region : added) {
            publishedCuts.putAll(region.noseCuts);
            region.noseFits.forEach(noses::setMatch);
        }
        visible.removeAll(removed);
        added.stream().filter(region -> !region.shells.isEmpty()).forEach(visible::add);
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
        private final LongSet noseMarkers = new LongOpenHashSet();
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
                if (smoothTanks && FuelTankBlock.isSmooth(state)) {
                    tanks.add(cell);
                    seeds.remove(cell);
                }
                if (fitNoses && NoseConeBlock.isVisible(state)) {
                    noseMarkers.add(cell);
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
        private final LongSet noseMarkers;
        private final LongSet chunks;
        final List<WorldShell> shells;
        private final Long2ObjectMap<Match> noseFits = new Long2ObjectOpenHashMap<>();
        private Long2IntMap noseCuts = Long2IntMaps.EMPTY_MAP;

        private Region(LongSet cells, LongSet tanks, LongSet noseMarkers, LongSet chunks, List<WorldShell> shells) {
            this.cells = cells;
            this.tanks = tanks;
            this.noseMarkers = noseMarkers;
            this.chunks = chunks;
            this.shells = shells;
        }

        private boolean hasShells() {
            return !shells.isEmpty() || !noseFits.isEmpty();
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
