package io.github.jxt159753.blockspaceprogram.experiment.batch;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;

public final class ShipBuildTrace {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MODE = System.getProperty("bsp.shipBatchBuild.mode", "baseline");
    private static final ThreadLocal<Entry> ENTRY = new ThreadLocal<>();
    private static final ThreadLocal<Sample> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> BUILT = new ThreadLocal<>();

    private ShipBuildTrace() {}

    public static <T> T overworldEntry(UUID ship, Supplier<T> enter) {
        var previous = ENTRY.get();
        ENTRY.set(new Entry(ship));
        try {
            return enter.get();
        } finally {
            if (previous == null) {
                ENTRY.remove();
            } else {
                ENTRY.set(previous);
            }
        }
    }

    public static void selectBody(UUID ship, ServerLevel level) {
        var entry = ENTRY.get();
        if (entry != null && entry.ship.equals(ship) && level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            entry.selected = true;
        }
    }

    public static Sample beginSpawn(int cells, int hull) {
        var entry = ENTRY.get();
        boolean ascent = entry != null && entry.selected;
        if (ascent) {
            ENTRY.remove();
        }
        return begin(ascent ? "overworld_entry" : "spawn", ascent && "batch".equals(MODE), cells, hull);
    }

    public static Sample beginRestore(int cells, int hull) {
        return begin("restore", false, cells, hull);
    }

    private static Sample begin(String kind, boolean batch, int cells, int hull) {
        var sample = new Sample(CURRENT.get(), kind, batch, cells, hull);
        CURRENT.set(sample);
        return sample;
    }

    public static Sample current() {
        return CURRENT.get();
    }

    public static void end(Sample sample) {
        if (sample.previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(sample.previous);
        }
    }

    public static void startTick() {
        BUILT.remove();
    }

    public static void finishTick(MinecraftServer server, long start) {
        if (BUILT.get() != null) {
            LOGGER.info("BSP411 tick mode={} tick={} elapsed_ns={}", MODE, server.getTickCount(), System.nanoTime() - start);
            BUILT.remove();
        }
    }

    private static final class Entry {
        private final UUID ship;
        private boolean selected;

        private Entry(UUID ship) {
            this.ship = ship;
        }
    }

    public static String contents(LevelPlot plot) {
        int count = 0;
        long checksum = 0;
        var origin = plot.getCenterBlock();
        for (var holder : plot.getLoadedChunks()) {
            var chunk = holder.getChunk();
            var pos = chunk.getPos();
            for (int index = 0; index < chunk.getSectionsCount(); index++) {
                var section = chunk.getSection(index);
                if (section.hasOnlyAir()) {
                    continue;
                }
                int minY = chunk.getSectionYFromSectionIndex(index) * 16;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            var state = section.getBlockState(x, y, z);
                            if (!state.isAir()) {
                                long cell = BlockPos.asLong(pos.getMinBlockX() + x - origin.getX(),
                                        minY + y - origin.getY(), pos.getMinBlockZ() + z - origin.getZ());
                                checksum += Long.rotateLeft(cell * 0x9e3779b97f4a7c15L, Block.getId(state));
                                count++;
                            }
                        }
                    }
                }
            }
        }
        return "blocks=" + count + " checksum=" + Long.toUnsignedString(checksum, 16);
    }
    public static String mass(ShipCollisionBody body) {
        var tracker = body.subLevel().getMassTracker();
        var origin = body.plotOrigin();
        var center = tracker.getCenterOfMass();
        var inertia = tracker.getInertiaTensor();
        return String.format(Locale.ROOT,
                "mass=%.9f center=%.9f,%.9f,%.9f inertia=%.9f,%.9f,%.9f,%.9f,%.9f,%.9f",
                tracker.getMass(), center.x() - origin.getX(), center.y() - origin.getY(), center.z() - origin.getZ(),
                inertia.m00(), inertia.m11(), inertia.m22(), inertia.m01(), inertia.m02(), inertia.m12());
    }

    public static final class Sample {
        private final Sample previous;
        private final String kind;
        public final boolean batch;
        private final int cells;
        private final int hull;
        private final long start = System.nanoTime();
        public long blocks;
        public long rebuildMass;
        public long mass;
        public long pose;
        public int chunks;
        public int sections;
        public int deferred;

        private Sample(Sample previous, String kind, boolean batch, int cells, int hull) {
            this.previous = previous;
            this.kind = kind;
            this.batch = batch;
            this.cells = cells;
            this.hull = hull;
        }

        public void log(ShipCollisionBody body) {
            long elapsed = System.nanoTime() - start;
            var level = body.subLevel().getLevel();
            LOGGER.info("BSP411 build mode={} kind={} path={} tick={} dimension={} body={} cells={} hull={} "
                            + "chunks={} sections={} deferred={} total_ns={} other_ns={} blocks_ns={} "
                            + "rebuild_ns={} mass_ns={} pose_ns={} {}",
                    MODE, kind, batch ? "batch" : "per_block", level.getServer().getTickCount(), level.dimension().location(),
                    body.subLevel().getUniqueId(), cells, hull, chunks, sections, deferred, elapsed,
                    elapsed - blocks - rebuildMass - mass - pose, blocks, rebuildMass, mass, pose,
                    mass(body));
            BUILT.set(true);
        }
    }
}
