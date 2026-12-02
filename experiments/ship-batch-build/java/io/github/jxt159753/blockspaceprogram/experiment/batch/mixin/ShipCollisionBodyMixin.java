package io.github.jxt159753.blockspaceprogram.experiment.batch.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.AirMass;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.SolidBlock;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = ShipCollisionBody.class, remap = false)
abstract class ShipCollisionBodyMixin {
    @Shadow
    private void setPlotBlock(BlockPos pos, BlockState state, int flags) {
        throw new AssertionError();
    }

    @WrapMethod(method = "spawn(Lnet/minecraft/server/level/ServerLevel;Ljava/lang/String;Ljava/util/Map;Ljava/util/Map;"
            + "Ljava/util/List;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;)"
            + "Lio/github/jxt159753/blockspaceprogram/collision/ShipCollisionBody;")
    private static ShipCollisionBody bsp$traceSpawn(ServerLevel level, String name, Map<BlockPos, Cell> cells,
            Map<BlockPos, SolidBlock> hull, List<AirMass> airMass, Vector3dc origin, Quaterniondc orientation,
            Operation<ShipCollisionBody> original) {
        var sample = ShipBuildTrace.begin("spawn", cells.size(), hull.size());
        try {
            var body = original.call(level, name, cells, hull, airMass, origin, orientation);
            sample.log(body);
            return body;
        } finally {
            ShipBuildTrace.end();
        }
    }

    @WrapMethod(method = "restoreBlocks")
    private void bsp$traceRestore(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull, List<AirMass> airMass,
            Operation<Void> original) {
        var sample = ShipBuildTrace.begin("restore", cells.size(), hull.size());
        try {
            original.call(cells, hull, airMass);
            sample.log(bsp$body());
        } finally {
            ShipBuildTrace.end();
        }
    }

    @WrapMethod(method = "placeBlocks")
    private void bsp$placeBlocks(Set<BlockPos> positions, Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull,
            Operation<Void> original) {
        long start = System.nanoTime();
        var sample = ShipBuildTrace.current();
        if (ShipBuildTrace.BATCH) {
            bsp$fillChunks(positions, cells, hull, sample);
        } else {
            original.call(positions, cells, hull);
        }
        sample.blocks = System.nanoTime() - start;
    }

    @WrapMethod(method = "assignMass")
    private void bsp$assignMass(Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull, List<AirMass> airMass,
            Operation<Void> original) {
        var sample = ShipBuildTrace.current();
        if (ShipBuildTrace.BATCH && sample.kind.equals("spawn")) {
            long start = System.nanoTime();
            bsp$body().subLevel().buildMassTracker();
            sample.rebuildMass = System.nanoTime() - start;
        }
        long start = System.nanoTime();
        original.call(cells, hull, airMass);
        if (ShipBuildTrace.BATCH) {
            var body = bsp$body();
            var subLevel = body.subLevel();
            subLevel.logicalPose().rotationPoint().set(subLevel.getMassTracker().getCenterOfMass());
            body.pipeline().onStatsChanged(subLevel);
        }
        sample.mass = System.nanoTime() - start;
    }

    @WrapMethod(method = "positionFromOrigin")
    private void bsp$tracePose(Vector3dc origin, Quaterniondc orientation, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(origin, orientation);
        ShipBuildTrace.current().pose = System.nanoTime() - start;
    }

    @Unique
    private void bsp$fillChunks(Set<BlockPos> positions, Map<BlockPos, Cell> cells, Map<BlockPos, SolidBlock> hull,
            ShipBuildTrace.Sample sample) {
        var body = bsp$body();
        var subLevel = body.subLevel();
        var level = subLevel.getLevel();
        var plot = subLevel.getPlot();
        BlockPos origin = body.plotOrigin();
        var chunks = new LinkedHashMap<ChunkPos, LevelChunk>();
        for (BlockPos pos : positions) {
            BlockPos absolute = origin.offset(pos);
            var chunk = new ChunkPos(absolute);
            if (!plot.contains(chunk) || level.isOutsideBuildHeight(absolute)) {
                throw new IllegalArgumentException("Ship blocks exceed the ship plot bounds");
            }
            if (plot.getChunkHolder(plot.toLocal(chunk)) == null) {
                chunks.computeIfAbsent(chunk, key -> new LevelChunk(level, key));
            }
        }
        var deferred = new LinkedHashMap<BlockPos, BlockState>();
        var collisionBlock = (CollisionCellBlockAccess) BlockSpaceProgram.SHIP_COLLISION_CELL.get();
        cells.forEach((pos, cell) -> bsp$fillBlock(origin, pos, collisionBlock.bsp$cellState(cell), chunks, deferred));
        hull.forEach((pos, block) -> bsp$fillBlock(origin, pos, block.state(), chunks, deferred));

        // Publish all chunks before Rapier reads neighboring blocks to bake their collision shapes.
        for (var chunk : chunks.values()) {
            Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
            var pos = chunk.getPos();
            plot.addChunkHolder(plot.toLocal(pos), PlotChunkHolder.create(level, pos, plot.getLightEngine(), chunk), true);
            chunk.setUnsaved(true);
        }
        sample.chunks = chunks.size();
        var pipeline = body.pipeline();
        if (chunks.values().stream().anyMatch(chunk -> !chunk.isEmpty())) {
            // Rapier's sub-level octree needs its plot bounds before it accepts complete sections.
            pipeline.onStatsChanged(subLevel);
        }
        var tickets = body.container().physicsSystem().getTicketManager();
        for (var chunk : chunks.values()) {
            var pos = chunk.getPos();
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                var section = chunk.getSection(i);
                if (section.hasOnlyAir()) {
                    continue;
                }
                int y = chunk.getSectionYFromSectionIndex(i);
                tickets.addTicketForSection(level, SectionPos.of(pos, y));
                pipeline.handleChunkSectionAddition(section, pos.x, y, pos.z, true);
                sample.sections++;
                ShipBuildTrace.afterSection(body);
            }
        }
        // Existing sections and blocks with lifecycle callbacks still take the normal write path.
        deferred.forEach((pos, state) -> setPlotBlock(pos, state, cells.containsKey(pos)
                ? Block.UPDATE_CLIENTS : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        sample.deferred = deferred.size();
    }

    @Unique
    private static void bsp$fillBlock(BlockPos origin, BlockPos pos, BlockState state, Map<ChunkPos, LevelChunk> chunks,
            Map<BlockPos, BlockState> deferred) {
        var absolute = origin.offset(pos);
        var chunk = chunks.get(new ChunkPos(absolute));
        var block = state.getBlock();
        if (chunk == null || (block.getClass() != Block.class && block != BlockSpaceProgram.SHIP_COLLISION_CELL.get()
                && block != BlockSpaceProgram.FAIRING_PANEL.get())) {
            deferred.put(pos, state);
            return;
        }
        chunk.getSection(chunk.getSectionIndex(absolute.getY())).setBlockState(SectionPos.sectionRelative(absolute.getX()),
                SectionPos.sectionRelative(absolute.getY()), SectionPos.sectionRelative(absolute.getZ()), state);
    }

    @Unique
    private ShipCollisionBody bsp$body() {
        return (ShipCollisionBody) (Object) this;
    }
}
