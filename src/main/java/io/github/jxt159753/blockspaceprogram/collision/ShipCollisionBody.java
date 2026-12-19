package io.github.jxt159753.blockspaceprogram.collision;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.PartBox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A generated Sable body. Its owner manages the lifetime and regenerates it from the part layout. */
public record ShipCollisionBody(ServerSubLevelContainer container, ServerSubLevel subLevel, BlockPos plotOrigin) {
    private static final int HULL_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public enum BuildMode { PER_BLOCK, BATCHED }

    public record SolidBlock(BlockState state, double mass) {}

    public record AirMass(BlockPos position, double mass, Vec3 inertiaPerUnitMass) {}

    /** Creates one body from the parts of a connected ship. Call on the server thread with Sable loaded. */
    public static ShipCollisionBody spawn(ServerLevel level, String name, List<PartBox> parts,
            Vector3dc worldOrigin, Quaterniondc orientation) {
        return spawn(level, name, ShipCollisionLayout.rasterize(parts), worldOrigin, orientation);
    }

    public static ShipCollisionBody spawn(ServerLevel level, String name, Map<BlockPos, Cell> cells,
            Vector3dc worldOrigin, Quaterniondc orientation) {
        return spawn(level, name, cells, Map.of(), List.of(), worldOrigin, orientation);
    }

    public static ShipCollisionBody spawn(ServerLevel level, String name, Map<BlockPos, Cell> cells,
            Map<BlockPos, SolidBlock> hull, List<AirMass> airMass, Vector3dc worldOrigin, Quaterniondc orientation) {
        return spawn(level, name, cells, hull, airMass, worldOrigin, orientation, BuildMode.PER_BLOCK);
    }

    public static ShipCollisionBody spawn(ServerLevel level, String name, Map<BlockPos, Cell> cells,
            Map<BlockPos, SolidBlock> hull, List<AirMass> airMass, Vector3dc worldOrigin, Quaterniondc orientation,
            BuildMode buildMode) {
        double mass = cells.values().stream().mapToDouble(Cell::mass).sum()
                + hull.values().stream().mapToDouble(SolidBlock::mass).sum()
                + airMass.stream().mapToDouble(AirMass::mass).sum();
        if (!Double.isFinite(mass) || mass <= 0) {
            throw new IllegalArgumentException("A ship needs positive, finite mass");
        }
        var positions = positions(cells, hull);
        int lowest = positions.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        int highest = positions.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        int minOriginY = level.getMinBuildHeight() - lowest;
        int maxOriginY = level.getMaxBuildHeight() - 1 - highest;
        if (minOriginY > maxOriginY) {
            throw new IllegalArgumentException("Collision cells exceed the ship plot height");
        }

        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        Pose3d initial = new Pose3d();
        initial.position().set(worldOrigin);
        initial.orientation().set(orientation);
        ServerSubLevel subLevel = (ServerSubLevel) container.allocateNewSubLevel(initial);
        var plot = subLevel.getPlot();
        BlockPos plotCenter = plot.getCenterBlock();
        BlockPos origin = plotCenter.atY(Math.clamp(plotCenter.getY(), minOriginY, maxOriginY));
        ShipCollisionBody body = new ShipCollisionBody(container, subLevel, origin);
        try {
            subLevel.setName(name);
            if (buildMode == BuildMode.BATCHED) {
                body.placeBlocksInBatches(positions, cells, hull);
                subLevel.buildMassTracker();
            } else {
                body.placeBlocks(positions, cells, hull);
            }
            body.assignMass(cells, hull, airMass);
            if (buildMode == BuildMode.BATCHED) {
                subLevel.logicalPose().rotationPoint().set(subLevel.getMassTracker().getCenterOfMass());
                body.pipeline().onStatsChanged(subLevel);
            }
            body.positionFromOrigin(worldOrigin, orientation);
            return body;
        } catch (RuntimeException error) {
            body.remove();
            throw error;
        }
    }

    private static Set<BlockPos> positions(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull) {
        var positions = new HashSet<>(cells.keySet());
        positions.addAll(hull.keySet());
        if (positions.size() != cells.size() + hull.size()) {
            throw new IllegalArgumentException("A collision cell overlaps a hull block");
        }
        return positions;
    }

    private void placeBlocks(Set<BlockPos> positions, Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull) {
        missingPlotChunks(positions).forEach(subLevel.getPlot()::newEmptyChunk);
        var collisionBlock = BlockSpaceProgram.SHIP_COLLISION_CELL.get();
        cells.forEach((pos, cell) -> setPlotBlock(pos, collisionBlock.state(cell), Block.UPDATE_CLIENTS));
        hull.forEach((pos, block) -> setPlotBlock(pos, block.state(), HULL_UPDATE_FLAGS));
    }

    private Set<ChunkPos> missingPlotChunks(Set<BlockPos> positions) {
        var plot = subLevel.getPlot();
        Set<ChunkPos> missing = new HashSet<>();
        for (BlockPos pos : positions) {
            var absolute = plotOrigin.offset(pos);
            var chunk = new ChunkPos(absolute);
            if (!plot.contains(chunk) || subLevel.getLevel().isOutsideBuildHeight(absolute)) {
                throw new IllegalArgumentException("Ship blocks exceed the ship plot bounds");
            }
            if (plot.getChunkHolder(plot.toLocal(chunk)) == null) {
                missing.add(chunk);
            }
        }
        return missing;
    }

    private void placeBlocksInBatches(Set<BlockPos> positions, Map<BlockPos, Cell> cells,
            Map<BlockPos, SolidBlock> hull) {
        var level = subLevel.getLevel();
        var plot = subLevel.getPlot();
        var missing = missingPlotChunks(positions);
        var chunks = new HashMap<ChunkPos, LevelChunk>();
        var deferred = new LinkedHashMap<BlockPos, BlockState>();
        var collisionBlock = BlockSpaceProgram.SHIP_COLLISION_CELL.get();
        cells.forEach((pos, cell) -> fillBatchBlock(pos, collisionBlock.state(cell), missing, chunks, deferred));
        hull.forEach((pos, block) -> fillBatchBlock(pos, block.state(), missing, chunks, deferred));

        for (var chunk : chunks.values()) {
            Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
            var pos = chunk.getPos();
            plot.addChunkHolder(plot.toLocal(pos), PlotChunkHolder.create(level, pos, plot.getLightEngine(), chunk), true);
            chunk.setUnsaved(true);
        }
        if (!chunks.isEmpty()) {
            var pipeline = pipeline();
            // Rapier must initialize the body's plot bounds before registering its collision sections.
            pipeline.onStatsChanged(subLevel);
            var tickets = container.physicsSystem().getTicketManager();
            for (var chunk : chunks.values()) {
                var pos = chunk.getPos();
                for (int index = 0; index < chunk.getSectionsCount(); index++) {
                    var section = chunk.getSection(index);
                    if (!section.hasOnlyAir()) {
                        int y = chunk.getSectionYFromSectionIndex(index);
                        tickets.addTicketForSection(level, SectionPos.of(pos, y));
                        pipeline.handleChunkSectionAddition(section, pos.x, y, pos.z, true);
                    }
                }
            }
        }
        missing.removeAll(chunks.keySet());
        missing.forEach(plot::newEmptyChunk);
        deferred.forEach((pos, state) -> setPlotBlock(pos, state, cells.containsKey(pos)
                ? Block.UPDATE_CLIENTS : HULL_UPDATE_FLAGS));
    }

    private void fillBatchBlock(BlockPos pos, BlockState state, Set<ChunkPos> missing,
            Map<ChunkPos, LevelChunk> chunks, Map<BlockPos, BlockState> deferred) {
        var absolute = plotOrigin.offset(pos);
        var chunkPos = new ChunkPos(absolute);
        var block = state.getBlock();
        // Use normal writes for existing chunks, fluids and blocks that may need placement callbacks.
        boolean plainBlock = block.getClass() == Block.class || block == BlockSpaceProgram.SHIP_COLLISION_CELL.get();
        if (!plainBlock || state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || !missing.contains(chunkPos)) {
            deferred.put(pos, state);
            return;
        }
        var chunk = chunks.computeIfAbsent(chunkPos, key -> new LevelChunk(subLevel.getLevel(), key));
        var section = chunk.getSection(chunk.getSectionIndex(absolute.getY()));
        section.setBlockState(SectionPos.sectionRelative(absolute.getX()), SectionPos.sectionRelative(absolute.getY()),
                SectionPos.sectionRelative(absolute.getZ()), state);
    }

    private void setPlotBlock(BlockPos pos, BlockState state, int flags) {
        BlockPos absolute = plotOrigin.offset(pos);
        // The level's chunk cache can still point at the previous plot when its slot is reused this tick.
        var chunk = plotChunk(absolute);
        var before = chunk.getBlockState(absolute);
        if (before == state) {
            return;
        }
        if (chunk.setBlockState(absolute, state, false) == null) {
            throw new IllegalStateException("Unable to write ship block " + pos);
        }
        subLevel.getLevel().markAndNotifyBlock(absolute, chunk, before, state, flags, 512);
    }

    private LevelChunk plotChunk(BlockPos absolute) {
        var plot = subLevel.getPlot();
        return plot.getChunkHolder(plot.toLocal(new ChunkPos(absolute))).getChunk();
    }

    private void positionFromOrigin(Vector3dc worldOrigin, Quaterniondc orientation) {
        // Sable positions the center of mass, while the layout is relative to the ship origin.
        Vector3d center = new Vector3d(subLevel.getMassTracker().getCenterOfMass());
        Vector3d position = orientation.transform(center.sub(plotOrigin.getX(), plotOrigin.getY(), plotOrigin.getZ()))
                .add(worldOrigin);
        pipeline().teleport(subLevel, position, orientation);
        subLevel.updateLastPose();
        subLevel.updateBoundingBox();
    }

    /** Restores the immutable design into the existing plot so saved player tracking keeps its body id. */
    public void restoreBlocks(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull, List<AirMass> airMass) {
        var pose = subLevel.logicalPose();
        var origin = pose.transformPosition(new Vector3d(plotOrigin.getX(), plotOrigin.getY(), plotOrigin.getZ()));
        var orientation = new Quaterniond(pose.orientation());
        var previousCenter = new Vector3d(pose.position());
        var pipeline = pipeline();
        var linear = pipeline.getLinearVelocity(subLevel, new Vector3d());
        var angular = pipeline.getAngularVelocity(subLevel, new Vector3d());
        var positions = positions(cells, hull);
        var extras = new ArrayList<BlockPos>();
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var bounds = holder.getBoundingBox();
            if (bounds == null) {
                continue;
            }
            int x = holder.getPos().getMinBlockX();
            int z = holder.getPos().getMinBlockZ();
            for (BlockPos absolute : BlockPos.betweenClosed(x + bounds.minX(), bounds.minY(), z + bounds.minZ(),
                    x + bounds.maxX(), bounds.maxY(), z + bounds.maxZ())) {
                if (!holder.getChunk().getBlockState(absolute).isAir()) {
                    BlockPos local = absolute.subtract(plotOrigin);
                    if (!positions.contains(local)) {
                        extras.add(local);
                    }
                }
            }
        }
        placeBlocks(positions, cells, hull);
        extras.forEach(pos -> setPlotBlock(pos, Blocks.AIR.defaultBlockState(), HULL_UPDATE_FLAGS));
        applyMass(new HullLayout(cells, hull, airMass), origin, orientation, previousCenter, linear, angular);
    }

    public record HullLayout(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> blocks, List<AirMass> airMass) {}

    /**
     * The plot and rigid body must survive a live edit. Only rewrite changed states so that, for example,
     * an open hatch elsewhere stays open. Rebuild mass from the current resource totals in both directions.
     */
    public void editHull(Map<BlockPos, SolidBlock> before, HullLayout after, Supplier<HullLayout> restore, Runnable publish) {
        var changes = new LinkedHashMap<BlockPos, BlockState>();
        after.blocks().forEach((pos, block) -> {
            var old = before.get(pos);
            if (old == null || old.state() != block.state()) changes.put(pos, block.state());
        });
        before.keySet().stream().filter(pos -> !after.blocks().containsKey(pos))
                .forEach(pos -> changes.put(pos, Blocks.AIR.defaultBlockState()));
        if (changes.isEmpty()) throw new IllegalArgumentException("Empty ship edit");
        missingPlotChunks(changes.keySet()).forEach(subLevel.getPlot()::newEmptyChunk);
        var previous = new LinkedHashMap<BlockPos, BlockState>();
        for (var pos : changes.keySet()) {
            var absolute = plotOrigin.offset(pos);
            var state = plotChunk(absolute).getBlockState(absolute);
            var expected = before.get(pos);
            if (expected == null ? !state.isAir() : !state.is(expected.state().getBlock())) {
                throw new IllegalStateException("Ship block no longer matches its layout at " + pos);
            }
            previous.put(pos, state);
        }

        var pose = subLevel.logicalPose();
        var origin = pose.transformPosition(new Vector3d(plotOrigin.getX(), plotOrigin.getY(), plotOrigin.getZ()));
        var orientation = new Quaterniond(pose.orientation());
        var center = new Vector3d(pose.position());
        var linear = pipeline().getLinearVelocity(subLevel, new Vector3d());
        var angular = pipeline().getAngularVelocity(subLevel, new Vector3d());
        try {
            changes.forEach((pos, state) -> setPlotBlock(pos, state, HULL_UPDATE_FLAGS));
            applyMass(after, origin, orientation, center, linear, angular);
            publish.run();
        } catch (RuntimeException error) {
            previous.forEach((pos, state) -> setPlotBlock(pos, state, HULL_UPDATE_FLAGS));
            applyMass(restore.get(), origin, orientation, center, linear, angular);
            throw error;
        }
    }

    private void applyMass(HullLayout layout, Vector3dc origin, Quaterniondc orientation, Vector3dc center,
            Vector3dc linear, Vector3dc angular) {
        subLevel.buildMassTracker();
        assignMass(layout.cells(), layout.blocks(), layout.airMass());
        positionFromOrigin(origin, orientation);
        var shift = subLevel.logicalPose().position().sub(center, new Vector3d());
        var velocity = angular.cross(shift, new Vector3d()).add(linear);
        pipeline().resetVelocity(subLevel);
        pipeline().addLinearAndAngularVelocity(subLevel, velocity, new Vector3d(angular));
    }

    /** Restores the ship's mass after Sable builds its tracker from block defaults. */
    private void assignMass(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull, List<AirMass> airMass) {
        ServerLevel level = subLevel.getLevel();
        // Add the part mass before removing the defaults so the tracker keeps a positive total.
        cells.forEach((pos, cell) -> {
            if (cell.mass() > 0) {
                changeCellMass(pos, cell, cell.mass());
            }
        });
        airMass.forEach(mass -> changeAirMass(mass, 1));
        hull.forEach((pos, block) -> {
            BlockPos absolute = plotOrigin.offset(pos);
            var state = plotChunk(absolute).getBlockState(absolute);
            double difference = block.mass() - PhysicsBlockPropertyHelper.getMass(level, absolute, state);
            if (difference != 0) {
                changeHullBlockMass(pos, difference);
            }
        });
        cells.keySet().forEach(pos -> {
            BlockPos absolute = plotOrigin.offset(pos);
            var state = plotChunk(absolute).getBlockState(absolute);
            double mass = PhysicsBlockPropertyHelper.getMass(level, absolute, state);
            if (mass > 0) {
                subLevel.getSelfMassTracker().addBlockMass(
                        level, state, absolute, -mass, PhysicsBlockPropertyHelper.getInertia(level, absolute, state));
            }
        });
        subLevel.updateMergedMassData(0);
    }

    public void changeCellMass(BlockPos pos, Cell cell, double change) {
        BlockPos absolute = plotOrigin.offset(pos);
        ServerLevel level = subLevel.getLevel();
        subLevel.getSelfMassTracker().addBlockMass(
                level, plotChunk(absolute).getBlockState(absolute), absolute, change, cell.inertiaPerUnitMass());
    }

    public void changeHullBlockMass(BlockPos pos, double change) {
        BlockPos absolute = plotOrigin.offset(pos);
        ServerLevel level = subLevel.getLevel();
        var state = plotChunk(absolute).getBlockState(absolute);
        subLevel.getSelfMassTracker().addBlockMass(level, state, absolute, change,
                PhysicsBlockPropertyHelper.getInertia(level, absolute, state));
    }

    public void changeAirMass(AirMass air, double multiplier) {
        subLevel.getSelfMassTracker().addBlockMass(subLevel.getLevel(), Blocks.AIR.defaultBlockState(),
                plotOrigin.offset(air.position()), air.mass() * multiplier, air.inertiaPerUnitMass());
    }

    public PhysicsPipeline pipeline() {
        return container.physicsSystem().getPipeline();
    }

    public void remove() {
        if (container.getSubLevel(subLevel.getUniqueId()) == subLevel) {
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        }
    }
}
