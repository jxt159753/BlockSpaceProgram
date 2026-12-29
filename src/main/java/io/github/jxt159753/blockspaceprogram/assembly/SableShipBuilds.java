package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.util.BitSet;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.slf4j.Logger;

/** One shared construction queue per server. Only the final publication changes ship ownership. */
final class SableShipBuilds {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Map<UUID, Job>> QUEUES = new IdentityHashMap<>();
    private static final TicketType<ChunkPos> RESTORE_TICKET = TicketType.create(
            "blockspaceprogram:restore", Comparator.comparingLong(ChunkPos::toLong), 3);
    // Contact scans normally collect a ready ship within five ticks.
    private static final int READY_TIMEOUT = 40;

    private SableShipBuilds() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> prepareLoadedTerrain(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            var queue = QUEUES.remove(event.getServer());
            if (queue != null) List.copyOf(queue.values()).forEach(Job::cancel);
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                var queue = QUEUES.get(level.getServer());
                if (queue == null) return;
                for (var job : List.copyOf(queue.values())) {
                    if (job.ship.level() == level) job.cancel();
                }
            }
        });
    }

    private static void prepareLoadedTerrain(MinecraftServer server) {
        // Force-loaded Sable plots request the entire footprint at FULL synchronously in the first
        // physics step, before their ship entity even ticks. Include that terrain in world startup.
        int threshold = ShipServerConfig.batchBuildMinHullBlocks();
        if (threshold <= 0) return;
        for (var level : server.getAllLevels()) {
            var container = SubLevelContainer.getContainer(level);
            if (container == null) continue;
            for (var plot : container.collectForceLoadedSubLevels()) {
                var tag = plot.getUserDataTag();
                if (tag == null || !tag.hasUUID(SableShipJoints.OWNER) || !largePlot(plot, threshold)) continue;
                var chunks = new BoundingBox3d().set(plot.boundingBox()).expand(1).chunkBoundsFrom();
                // Request the footprint together at Sable's ENTITY_TICKING level. Its own tickets
                // take over on the first step, before these temporary startup tickets expire.
                for (int x = chunks.minX(); x <= chunks.maxX(); x++) {
                    for (int z = chunks.minZ(); z <= chunks.maxZ(); z++) {
                        var chunk = new ChunkPos(x, z);
                        level.getChunkSource().addRegionTicket(RESTORE_TICKET, chunk, 2, chunk);
                    }
                }
                for (int x = chunks.minX(); x <= chunks.maxX(); x++) {
                    for (int z = chunks.minZ(); z <= chunks.maxZ(); z++) level.getChunk(x, z);
                }
            }
        }
    }

    private static boolean largePlot(ServerSubLevel plot, int threshold) {
        int[] blocks = {0};
        for (var holder : plot.getPlot().getLoadedChunks()) {
            for (var section : holder.getChunk().getSections()) {
                if (section.hasOnlyAir()) continue;
                section.getStates().count((state, count) -> {
                    if (!state.isAir()) blocks[0] += count;
                });
                if (blocks[0] >= threshold) return true;
            }
        }
        return false;
    }

    @Nullable
    static Job find(ServerLevel level, UUID id) {
        var queue = QUEUES.get(level.getServer());
        return queue == null ? null : queue.get(id);
    }

    static void submit(AssembledShipEntity ship, Object source, ShipDesign design, BitSet damage,
            Function<AeroProjection, ShipFlightState> prepare,
            @Nullable ShipCollisionBody existing, CompoundTag saved, BooleanSupplier valid,
            @Nullable Consumer<Job> completed, Runnable aborted) {
        var queue = QUEUES.computeIfAbsent(ship.getServer(), ignored -> new LinkedHashMap<>());
        try {
            var job = new Job(ship, source, design, damage, prepare, existing, saved, valid, completed, aborted);
            if (queue.putIfAbsent(ship.getUUID(), job) != null) {
                throw new IllegalStateException("Ship is already under construction");
            }
        } catch (RuntimeException error) {
            aborted.run();
            throw error;
        }
    }

    private static void tick(MinecraftServer server) {
        var queue = QUEUES.get(server);
        if (queue == null || queue.isEmpty()) return;
        long budget = (long) (ShipServerConfig.BUILD_BUDGET_MILLIS.get() * 1_000_000);
        // Leave room for one indivisible lighting or native section call at the end of a slice.
        long deadline = System.nanoTime() + budget / 3;
        for (var job : List.copyOf(queue.values())) {
            if (queue.get(job.ship.getUUID()) != job) continue;
            try {
                if (!job.valid.getAsBoolean() || job.ready() && server.getTickCount() - job.readyTick > READY_TIMEOUT) {
                    job.cancel();
                } else if (!job.ready() && System.nanoTime() < deadline) {
                    job.step(deadline);
                }
            } catch (RuntimeException error) {
                LOGGER.warn("Failed to construct ship {}", job.ship.getUUID(), error);
                // A construction failure is not proof of a corrupt snapshot. In particular,
                // discarding a partially bound entity would also destroy its saved Sable plots.
                job.cancel();
            }
        }
    }

    static final class Job {
        final AssembledShipEntity ship;
        final Object source;
        private final Function<AeroProjection, ShipFlightState> prepare;
        private ShipAerodynamics.Projection projection;
        private long projectionNanos;
        private long stateNanos;
        private boolean projected;
        private AeroProjection surfaces;
        @Nullable private final ShipCollisionBody existing;
        private final CompoundTag saved;
        private final BooleanSupplier valid;
        @Nullable private final Consumer<Job> completed;
        private final Runnable aborted;
        private final int startTick;
        private final long startNanos = System.nanoTime();
        private ShipFlightState state;
        private SableShipJoints.Construction construction;
        private long peakWriteNanos;
        private int readyTick = -1;
        private boolean finished;

        private Job(AssembledShipEntity ship, Object source, ShipDesign design, BitSet damage,
                Function<AeroProjection, ShipFlightState> prepare,
                @Nullable ShipCollisionBody existing, CompoundTag saved, BooleanSupplier valid,
                @Nullable Consumer<Job> completed, Runnable aborted) {
            this.ship = ship;
            this.source = source;
            this.prepare = prepare;
            projection = new ShipAerodynamics.Projection(design, i -> design.nodes().get(i).shell() != null && damage.get(i));
            this.existing = existing;
            this.saved = saved;
            this.valid = valid;
            this.completed = completed;
            this.aborted = aborted;
            startTick = ship.getServer().getTickCount();
        }

        double seconds() {
            return (ship.getServer().getTickCount() - startTick) * 0.05;
        }

        boolean ready() {
            return readyTick >= 0;
        }

        private void step(long deadline) {
            if (!projected) {
                long start = System.nanoTime();
                projected = projection.advance(deadline);
                projectionNanos += System.nanoTime() - start;
                return;
            }
            if (surfaces == null) {
                long start = System.nanoTime();
                surfaces = projection.summarize();
                projectionNanos += System.nanoTime() - start;
                projection = null;
                return;
            }
            if (state == null) {
                long start = System.nanoTime();
                state = prepare.apply(surfaces);
                construction = new SableShipJoints.Construction(ship, state, existing, saved);
                stateNanos = System.nanoTime() - start;
                return;
            }
            long before = construction.writeNanos();
            boolean complete = construction.advance(deadline);
            peakWriteNanos = Math.max(peakWriteNanos, construction.writeNanos() - before);
            if (complete) {
                readyTick = ship.getServer().getTickCount();
                if (completed != null) completed.accept(this);
                // A restore is committed only after binding and attaching to the saved entity.
                if (existing != null) finish();
            }
        }

        StationHull.Timings timings() {
            return new StationHull.Timings(ship.getServer().getTickCount() - startTick,
                    (System.nanoTime() - startNanos) / 1e6, construction.writeNanos() / 1e6,
                    peakWriteNanos / 1e6, (stateNanos + construction.collisionNanos()) / 1e6,
                    (projectionNanos + construction.projectionNanos()) / 1e6);
        }

        void refreshPropellant(ShipPropellantData current) {
            state.refreshPropellant(current);
        }

        SableShipFlight publish(Vector3dc origin, Quaterniondc rotation) {
            if (!ready() || finished || !valid.getAsBoolean()) throw new IllegalStateException("Stale ship construction");
            var joints = construction.finish(origin, rotation);
            // A burn can change the mass after the individual plots have been prepared.
            state.commitFuelMass(joints);
            var flight = new SableShipFlight(ship, joints, state, state.layout(), existing != null);
            if (existing == null) finish();
            LOGGER.debug("Constructed {} blocks={} {}", ship.getUUID(), state.layout().hullBlockCount(), timings());
            return flight;
        }

        private void finish() {
            finished = true;
            remove();
        }

        void cancel() {
            if (finished) return;
            finish();
            try {
                if (construction != null) construction.cancel();
            } finally {
                aborted.run();
            }
        }

        private void remove() {
            var queue = QUEUES.get(ship.getServer());
            if (queue != null) queue.remove(ship.getUUID(), this);
        }
    }
}
