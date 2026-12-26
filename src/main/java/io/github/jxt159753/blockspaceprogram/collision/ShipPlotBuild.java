package io.github.jxt159753.blockspaceprogram.collision;

import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.HullLayout;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A server-thread cursor over a single rigid segment. No worker thread touches a chunk or the solver. */
public final class ShipPlotBuild {
    private enum Phase { FILL, HEIGHTMAPS, LIGHT, EXTRAS, CALLBACKS, MASS, COLLISIONS, DONE }

    private final ShipCollisionBody body;
    private final HullLayout layout;
    private final boolean restoring;
    private final Set<BlockPos> positions;
    private final Set<ChunkPos> missing = new HashSet<>();
    private final Map<ChunkPos, LevelChunk> chunks = new HashMap<>();
    private final Map<BlockPos, BlockState> deferred = new LinkedHashMap<>();
    private final Iterator<BlockPos> blocks;
    private Iterator<LevelChunk> pendingChunks;
    private Iterator<PlotChunkHolder> oldChunks;
    private Iterator<Map.Entry<BlockPos, BlockState>> callbacks;
    private Phase phase = Phase.FILL;
    private boolean suspended;
    private long writeNanos;
    private long collisionNanos;

    public static ShipPlotBuild begin(ServerLevel level, String name, HullLayout layout,
            @Nullable ShipCollisionBody saved) {
        long start = System.nanoTime();
        var positions = layout.cells().isEmpty() ? layout.blocks().keySet()
                : ShipCollisionBody.positions(layout.cells(), layout.blocks());
        var body = saved != null ? saved : ShipCollisionBody.allocate(level, name, layout.cells(), layout.blocks(),
                layout.airMass(), positions, new Vector3d(), new Quaterniond());
        var build = new ShipPlotBuild(body, positions, layout, saved != null);
        try {
            if (saved == null) build.suspend();
            build.collisionNanos += System.nanoTime() - start;
            return build;
        } catch (RuntimeException error) {
            build.cancel();
            throw error;
        }
    }

    ShipPlotBuild(ShipCollisionBody body, Set<BlockPos> positions, HullLayout layout, boolean restoring) {
        this.body = body;
        this.layout = layout;
        this.restoring = restoring;
        this.positions = positions;
        blocks = positions.iterator();
    }

    private void suspend() {
        // Sable 2.0.6 allocates an active body even for an empty plot. Retain the slot and UUID but
        // keep the unfinished plot out of ticking, tracking and the empty-mass removal pass.
        var plot = body.subLevel();
        if (!body.container().getAllSubLevels().remove(plot)) {
            throw new IllegalStateException("Missing newly allocated ship plot");
        }
        suspended = true;
        var level = plot.getLevel();
        var tracker = plot.getSelfMassTracker();
        // Give the solver the real mass and inertia before its first step. A temporary point
        // mass would let an incoming impulse spin the body up before the layout is attached.
        layout.cells().forEach((pos, cell) -> {
            if (cell.mass() > 0) tracker.addBlockMass(level, BlockSpaceProgram.SHIP_COLLISION_CELL.get().state(cell),
                    body.plotOrigin().offset(pos), cell.mass(), cell.inertiaPerUnitMass());
        });
        layout.airMass().forEach(mass -> body.changeAirMass(mass, 1));
        layout.blocks().forEach((pos, block) -> {
            var absolute = body.plotOrigin().offset(pos);
            tracker.addBlockMass(level, block.state(), absolute, block.mass(),
                    PhysicsBlockPropertyHelper.getInertia(level, absolute, block.state()));
        });
        plot.updateMergedMassData(0);
        plot.logicalPose().rotationPoint().set(plot.getMassTracker().getCenterOfMass());
        body.pipeline().onStatsChanged(plot);
        body.pipeline().teleport(plot, body.isolationPosition(), new Quaterniond());
    }

    private void resume() {
        if (suspended) {
            var plot = body.subLevel();
            body.container().getAllSubLevels().add(plot);
            suspended = false;
        }
    }

    public long writeNanos() {
        return writeNanos;
    }

    public long collisionNanos() {
        return collisionNanos;
    }

    public boolean step(long deadline) {
        if (phase == Phase.DONE) return true;
        if (body.subLevel().isRemoved()) throw new IllegalStateException("Ship plot unloaded during construction");
        long start = System.nanoTime();
        var current = phase;
        do {
            switch (phase) {
                case FILL -> {
                    for (int i = 0; i < 32 && blocks.hasNext(); i++) fill(blocks.next());
                    if (!blocks.hasNext()) {
                        pendingChunks = chunks.values().iterator();
                        phase = Phase.HEIGHTMAPS;
                    }
                }
                case HEIGHTMAPS -> {
                    if (pendingChunks.hasNext()) {
                        Heightmap.primeHeightmaps(pendingChunks.next(), ChunkStatus.FULL.heightmapsAfter());
                    } else {
                        // Start with shallow chunks. Introducing the entire vertical span first
                        // makes the first skylight propagation disproportionately expensive.
                        pendingChunks = chunks.values().stream().sorted(Comparator.comparingInt(ShipPlotBuild::depth)).iterator();
                        phase = Phase.LIGHT;
                    }
                }
                case LIGHT -> {
                    if (pendingChunks.hasNext()) {
                        light(pendingChunks.next());
                    } else {
                        oldChunks = body.subLevel().getPlot().getLoadedChunks().iterator();
                        phase = Phase.EXTRAS;
                    }
                }
                case EXTRAS -> {
                    if (restoring && oldChunks.hasNext()) {
                        findExtras(oldChunks.next());
                    } else {
                        body.pipeline().onStatsChanged(body.subLevel());
                        pendingChunks = chunks.values().iterator();
                        phase = Phase.COLLISIONS;
                    }
                }
                case CALLBACKS -> {
                    if (callbacks.hasNext()) {
                        var entry = callbacks.next();
                        var pos = entry.getKey();
                        var chunk = new ChunkPos(body.plotOrigin().offset(pos));
                        if (missing.remove(chunk)) body.subLevel().getPlot().newEmptyChunk(chunk);
                        body.setPlotBlock(pos, entry.getValue(), layout.cells().containsKey(pos)
                                ? Block.UPDATE_CLIENTS : ShipCollisionBody.HULL_UPDATE_FLAGS);
                    } else {
                        phase = Phase.MASS;
                    }
                }
                case MASS -> {
                    assignMass();
                    phase = Phase.DONE;
                }
                case COLLISIONS -> {
                    if (pendingChunks.hasNext()) register(pendingChunks.next());
                    else {
                        callbacks = deferred.entrySet().iterator();
                        phase = Phase.CALLBACKS;
                    }
                }
                default -> throw new IllegalStateException("Unexpected completed build");
            }
        } while (phase == current && System.nanoTime() < deadline);
        long elapsed = System.nanoTime() - start;
        if (current == Phase.MASS || current == Phase.COLLISIONS) collisionNanos += elapsed;
        else writeNanos += elapsed;
        return phase == Phase.DONE;
    }

    private void fill(BlockPos pos) {
        var absolute = body.plotOrigin().offset(pos);
        var chunkPos = new ChunkPos(absolute);
        var plot = body.subLevel().getPlot();
        if (!plot.contains(chunkPos) || body.subLevel().getLevel().isOutsideBuildHeight(absolute)) {
            throw new IllegalArgumentException("Ship blocks exceed the ship plot bounds");
        }
        if (!missing.contains(chunkPos) && plot.getChunkHolder(plot.toLocal(chunkPos)) == null) missing.add(chunkPos);
        var cell = layout.cells().get(pos);
        var state = cell == null ? layout.blocks().get(pos).state() : BlockSpaceProgram.SHIP_COLLISION_CELL.get().state(cell);
        // Existing chunks, fluids and blocks that may need placement callbacks use normal writes.
        if (!missing.contains(chunkPos) || (cell == null && state.getBlock().getClass() != Block.class)
                || state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) {
            deferred.put(pos, state);
            return;
        }
        var chunk = chunks.computeIfAbsent(chunkPos, key -> new LevelChunk(body.subLevel().getLevel(), key));
        var section = chunk.getSection(chunk.getSectionIndex(absolute.getY()));
        section.setBlockState(SectionPos.sectionRelative(absolute.getX()), SectionPos.sectionRelative(absolute.getY()),
                SectionPos.sectionRelative(absolute.getZ()), state);
    }

    private static int depth(LevelChunk chunk) {
        int count = 0;
        for (var section : chunk.getSections()) {
            if (!section.hasOnlyAir()) count++;
        }
        return count;
    }

    private void light(LevelChunk chunk) {
        var plot = body.subLevel().getPlot();
        var pos = chunk.getPos();
        plot.addChunkHolder(plot.toLocal(pos), PlotChunkHolder.create(body.subLevel().getLevel(), pos,
                plot.getLightEngine(), chunk), true);
        missing.remove(pos);
        chunk.setUnsaved(true);
    }

    private void findExtras(PlotChunkHolder holder) {
        var bounds = holder.getBoundingBox();
        if (bounds == null) return;
        int x = holder.getPos().getMinBlockX();
        int z = holder.getPos().getMinBlockZ();
        for (var absolute : BlockPos.betweenClosed(x + bounds.minX(), bounds.minY(), z + bounds.minZ(),
                x + bounds.maxX(), bounds.maxY(), z + bounds.maxZ())) {
            if (holder.getChunk().getBlockState(absolute).isAir()) continue;
            var local = absolute.subtract(body.plotOrigin());
            if (!positions.contains(local)) deferred.put(local, Blocks.AIR.defaultBlockState());
        }
    }

    private void assignMass() {
        var plot = body.subLevel();
        var level = plot.getLevel();
        // Only callback writes added Sable's default masses. The raw sections have already
        // been accounted for. Avoid scanning the empty cells inside the full ship bounds.
        if (!suspended) {
            layout.cells().forEach((pos, cell) -> {
                if (cell.mass() > 0) body.changeCellMass(pos, cell, cell.mass());
            });
            layout.airMass().forEach(mass -> body.changeAirMass(mass, 1));
            layout.blocks().forEach((pos, block) -> body.changeHullBlockMass(pos, block.mass()));
        }
        deferred.forEach((pos, state) -> {
            if (state.isAir()) return;
            var absolute = body.plotOrigin().offset(pos);
            double previous = PhysicsBlockPropertyHelper.getMass(level, absolute, state);
            if (previous > 0) body.changeHullBlockMass(pos, -previous);
        });
        plot.updateMergedMassData(0);
        plot.logicalPose().rotationPoint().set(plot.getMassTracker().getCenterOfMass());
        body.pipeline().onStatsChanged(plot);
    }

    private void register(LevelChunk chunk) {
        var level = body.subLevel().getLevel();
        var tickets = body.container().physicsSystem().getTicketManager();
        var pos = chunk.getPos();
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            var section = chunk.getSection(index);
            if (!section.hasOnlyAir()) {
                int y = chunk.getSectionYFromSectionIndex(index);
                tickets.addTicketForSection(level, SectionPos.of(pos, y));
                body.pipeline().handleChunkSectionAddition(section, pos.x, y, pos.z, true);
            }
        }
    }

    public ShipCollisionBody finish(Vector3dc origin, Quaterniondc orientation) {
        if (phase != Phase.DONE) throw new IllegalStateException("Incomplete ship plot");
        resume();
        body.pipeline().resetVelocity(body.subLevel());
        body.positionFromOrigin(origin, orientation);
        return body;
    }

    public void cancel() {
        if (!restoring) {
            resume();
            body.remove();
        }
    }
}
