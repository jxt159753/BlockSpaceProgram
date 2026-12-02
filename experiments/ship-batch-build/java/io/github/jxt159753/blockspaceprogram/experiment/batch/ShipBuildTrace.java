package io.github.jxt159753.blockspaceprogram.experiment.batch;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;

public final class ShipBuildTrace {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MODE = System.getProperty("bsp.shipBatchBuild.mode", "baseline");
    public static final boolean BATCH = "batch".equals(MODE);
    private static final ThreadLocal<Sample> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> BUILT = new ThreadLocal<>();
    private static boolean failNextSection;
    private static ShipCollisionBody failedBody;

    private ShipBuildTrace() {}

    public static Sample begin(String kind, int cells, int hull) {
        var sample = new Sample(kind, cells, hull);
        CURRENT.set(sample);
        return sample;
    }

    public static Sample current() {
        return CURRENT.get();
    }

    public static void end() {
        CURRENT.remove();
    }

    public static void startTick() {
        BUILT.remove();
    }

    public static void finishTick(MinecraftServer server, long start) {
        if (BUILT.get() != null) {
            LOGGER.info("BSP342 tick mode={} tick={} elapsed_ns={}", MODE, server.getTickCount(), System.nanoTime() - start);
            BUILT.remove();
        }
    }

    public static void failNextSection() {
        failedBody = null;
        failNextSection = true;
    }

    public static void afterSection(ShipCollisionBody body) {
        if (failNextSection) {
            failNextSection = false;
            failedBody = body;
            throw new IllegalStateException("BSP342 injected failure after registering a section");
        }
    }

    public static ShipCollisionBody takeFailedBody() {
        var result = failedBody;
        failedBody = null;
        failNextSection = false;
        return result;
    }

    public static String contents(LevelPlot plot) {
        int count = 0;
        long checksum = 0;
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
                                long cell = BlockPos.asLong(pos.getMinBlockX() + x, minY + y, pos.getMinBlockZ() + z);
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
        public final String kind;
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

        private Sample(String kind, int cells, int hull) {
            this.kind = kind;
            this.cells = cells;
            this.hull = hull;
        }

        public void log(ShipCollisionBody body) {
            long elapsed = System.nanoTime() - start;
            var level = body.subLevel().getLevel();
            LOGGER.info("BSP342 build mode={} kind={} tick={} dimension={} body={} cells={} hull={} "
                            + "chunks={} sections={} deferred={} total_ns={} other_ns={} blocks_ns={} "
                            + "rebuild_ns={} mass_ns={} pose_ns={} {}",
                    MODE, kind, level.getServer().getTickCount(), level.dimension().location(),
                    body.subLevel().getUniqueId(), cells, hull, chunks, sections, deferred, elapsed,
                    elapsed - blocks - rebuildMass - mass - pose, blocks, rebuildMass, mass, pose,
                    mass(body));
            BUILT.set(true);
        }
    }
}
