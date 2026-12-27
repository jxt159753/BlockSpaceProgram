package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.StationHull;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Station construction and steady-state tick times in a dedicated orbital scene. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class StationBenchmark {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Trial> RUNS = new IdentityHashMap<>();
    private static final ChunkPos CENTER = new ChunkPos(0, 0);
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("bsp_station_bench", Comparator.comparingLong(ChunkPos::toLong));
    private static final int WARMUP = 100;

    private StationBenchmark() {}

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        var station = Commands.literal("station")
                .then(Commands.literal("stop").executes(ctx -> finish(ctx.getSource().getServer())));
        for (int size : new int[]{16000, 32000, 64000}) {
            station.then(Commands.literal(Integer.toString(size))
                    .executes(ctx -> start(ctx.getSource().getPlayerOrException(), size, 600))
                    .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 12000)).executes(ctx ->
                            start(ctx.getSource().getPlayerOrException(), size, IntegerArgumentType.getInteger(ctx, "ticks")))));
        }
        return station;
    }

    static boolean active(MinecraftServer server) {
        return RUNS.containsKey(server);
    }

    private static int start(ServerPlayer player, int size, int ticks) {
        var server = player.serverLevel().getServer();
        var region = OrbitalRegion.get(server);
        var space = server.getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        if (space == null || BenchmarkCommands.busy(server) || player.isPassenger() || !player.isCreative()
                || !region.availableForBenchmark(space) || server.getPlayerCount() != 1) {
            player.sendSystemMessage(BenchmarkReport.text("station_requires"));
            return 0;
        }
        var trial = new Trial(player, space, size, ticks);
        try {
            var sample = StationHull.measure(space, size);
            LOGGER.info("Station {} wire={} saved={} mergeMs={} saveMs={} loadMs={}", size, sample.wireBytes(),
                    sample.savedBytes(), sample.mergeMillis(), sample.saveMillis(), sample.loadMillis());
            if (!region.enterBenchmark(player, space, OrbitalRegion.ORIGIN.add(35, 250, -45), 38, 77)) return 0;
            RUNS.put(server, trial);
            space.getChunkSource().addRegionTicket(TICKET, CENTER, 2, CENTER);
            space.getChunk(0, 0);
            trial.ship = StationHull.spawn(space, sample.design(), OrbitalRegion.ORIGIN, times -> {
                trial.published = System.nanoTime();
                LOGGER.info("Station {} buildTicks={} elapsedMs={} writeMs={} peakWriteMs={} collisionMassMs={} projectionMs={} networkEncodeMs={}",
                        size, times.ticks(), times.elapsedMs(), times.writeMs(), times.peakWriteMs(), times.collisionMassMs(),
                        times.projectionMs(), sample.networkEncodeMillis());
                region.addBenchmarkShip(trial.ship);
            });
            player.sendSystemMessage(BenchmarkReport.text("station_started", size, WARMUP, ticks));
            return 1;
        } catch (Exception ex) {
            LOGGER.error("Station benchmark failed", ex);
            player.sendSystemMessage(BenchmarkReport.text("failed"));
            finish(server);
            return 0;
        }
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var trial = RUNS.get(player.getServer());
            if (trial != null && event.getTarget() == trial.ship && trial.published != 0) {
                LOGGER.info("Station {} publishToTrackingMs={}", trial.size, StationHull.elapsed(trial.published));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void before(ServerTickEvent.Pre event) {
        var trial = RUNS.get(event.getServer());
        if (trial != null) trial.start = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void after(ServerTickEvent.Post event) {
        var trial = RUNS.get(event.getServer());
        if (trial == null || trial.start == 0) return;
        if (trial.player.hasDisconnected() || trial.player.serverLevel() != trial.space
                || trial.ship.isRemoved() || event.getServer().getPlayerCount() > 1) {
            LOGGER.warn("Station {} interrupted at tick {}", trial.size, trial.index);
            finish(event.getServer());
            return;
        }
        if (trial.published == 0) return;
        if (trial.index >= 0) trial.elapsed[trial.index] = StationHull.elapsed(trial.start);
        if (++trial.index == trial.elapsed.length) {
            var times = trial.elapsed;
            Arrays.sort(times);
            LOGGER.info("Station {} ticks={} avgMs={} medianMs={} p95Ms={} maxMs={}", trial.size, times.length,
                    Arrays.stream(times).average().orElseThrow(), times[times.length / 2],
                    times[times.length * 95 / 100], times[times.length - 1]);
            trial.player.sendSystemMessage(BenchmarkReport.text("station_finished", trial.size, times.length));
            finish(event.getServer());
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        finish(event.getServer());
    }

    static int finish(MinecraftServer server) {
        var t = RUNS.remove(server);
        if (t == null) return 0;
        try {
            long start = System.nanoTime();
            if (t.ship != null) StationHull.discard(t.ship);
            LOGGER.info("Station {} discardMs={}", t.size, StationHull.elapsed(start));
        } finally {
            t.space.getChunkSource().removeRegionTicket(TICKET, CENTER, 2, CENTER);
            OrbitalRegion.get(server).endBenchmark();
            if (!t.player.hasDisconnected() && t.player.serverLevel() == t.space) {
                SableShipFlight.movePlayer(t.player, t.home, t.position, Vec3.ZERO, t.yaw, t.pitch);
            }
        }
        return 1;
    }

    private static final class Trial {
        final ServerPlayer player;
        final ServerLevel home;
        final ServerLevel space;
        final Vec3 position;
        final float yaw;
        final float pitch;
        final int size;
        final double[] elapsed;
        AssembledShipEntity ship;
        long start;
        long published;
        int index = -WARMUP;

        Trial(ServerPlayer player, ServerLevel space, int size, int count) {
            this.player = player;
            home = player.serverLevel();
            this.space = space;
            position = SableShipFlight.worldPosition(player);
            yaw = player.getYRot();
            pitch = player.getXRot();
            this.size = size;
            elapsed = new double[count];
        }
    }
}
