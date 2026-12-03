package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.HandoffTestShip;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.TimeWarpFixtures;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class TimeWarpMeasurement {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Run> RUNS = new HashMap<>();
    private static final int SAMPLE_TICKS = 200;
    private static final Vec3 DROP = new Vec3(8, 12_000, 8);
    private static final Vec3 BURN = new Vec3(12, 12_000, 8);

    private TimeWarpMeasurement() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!ModList.get().isLoaded("sable")) {
            return;
        }
        event.getDispatcher().register(Commands.literal("bsp_warp_measure")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("physics").then(Commands.argument("multiplier", IntegerArgumentType.integer(1, 4))
                        .executes(context -> physics(context.getSource(), IntegerArgumentType.getInteger(context, "multiplier")))))
                .then(Commands.literal("launch").then(Commands.argument("pad", BlockPosArgument.blockPos())
                        .executes(context -> onPad(context.getSource(), BlockPosArgument.getLoadedBlockPos(context, "pad"), true))))
                .then(Commands.literal("landed").then(Commands.argument("pad", BlockPosArgument.blockPos())
                        .executes(context -> onPad(context.getSource(), BlockPosArgument.getLoadedBlockPos(context, "pad"), false))))
                .then(Commands.literal("status").executes(context -> status(context.getSource()))));
    }

    private static int physics(CommandSourceStack source, int multiplier) {
        var server = source.getServer();
        var ticks = server.tickRateManager();
        if (RUNS.containsKey(server) || TimeWarpTrial.status(server) != null || ticks.isFrozen() || ticks.isSprinting()
                || TimeWarpFixtures.paused(server.overworld())) {
            return fail(source, "busy");
        }
        var level = server.overworld();
        var design = HandoffTestShip.design(level, false);
        var drop = AssembledShipEntity.spawnBenchmark(level, design, DROP);
        var burn = AssembledShipEntity.spawnBenchmark(level, design, BURN);
        if (drop == null || burn == null) {
            if (drop != null) {
                drop.discard();
            }
            if (burn != null) {
                burn.discard();
            }
            return fail(source, "fixture_failed");
        }
        var rate = TrialTickRate.apply(null, ticks.tickrate(), multiplier);
        ticks.setTickRate(rate.applied());
        RUNS.put(server, new PhysicsRun(level, drop, burn, rate));
        return 1;
    }

    private static int onPad(CommandSourceStack source, BlockPos pad, boolean launch) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var server = source.getServer();
        if (RUNS.containsKey(server) || player.isPassenger() || TimeWarpFixtures.paused(player.serverLevel())) {
            return fail(source, "busy");
        }
        var ship = TimeWarpFixtures.onPad(player, pad, launch);
        if (ship == null) {
            return fail(source, "fixture_failed");
        }
        if (launch) {
            RUNS.put(server, new AscentRun(player, ship));
        }
        return 1;
    }

    private static int status(CommandSourceStack source) {
        var server = source.getServer();
        var player = source.getPlayer();
        var level = source.getLevel();
        var ship = player == null ? null : SableShipFlight.carriedShip(player);
        var state = ship == null ? null : ship.activeFlight().telemetry();
        long time = OrbitalSavedData.get(server).orbitTicks();
        boolean paused = TimeWarpFixtures.paused(level);
        LOGGER.info("WARP428 status dimension={} tps={} orbit_tick={} physics_paused={} ship={}",
                level.dimension().location(), server.tickRateManager().tickrate(), time, paused, state);
        source.sendSuccess(() -> TimeWarpTrial.message("reading", server.tickRateManager().tickrate(), time,
                TimeWarpTrial.message(paused ? "paused" : "running")), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String key) {
        source.sendFailure(TimeWarpTrial.message(key));
        return 0;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTick(ServerTickEvent.Pre event) {
        var run = RUNS.get(event.getServer());
        if (run != null) {
            run.tickStarted = System.nanoTime();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var run = RUNS.get(server);
        if (run != null && run.update()) {
            RUNS.remove(server);
            run.close();
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        var run = RUNS.remove(event.getServer());
        if (run != null) {
            run.close();
        }
    }

    private abstract static class Run {
        final MinecraftServer server;
        final long started = System.nanoTime();
        long tickStarted;
        long spent;
        int ticks;

        Run(MinecraftServer server) {
            this.server = server;
        }

        void sample() {
            if (tickStarted != 0) {
                spent += System.nanoTime() - tickStarted;
                ticks++;
            }
        }

        String timing(long start) {
            double wall = (System.nanoTime() - start) / 1e9;
            return String.format(Locale.ROOT, "ticks=%d wall_s=%.3f mspt=%.3f actual_x=%.3f", ticks, wall,
                    spent / (ticks * 1e6), ticks / (20 * wall));
        }

        abstract boolean update();

        void close() {}
    }

    private static final class PhysicsRun extends Run {
        private final AssembledShipEntity drop;
        private final AssembledShipEntity burn;
        private final TrialTickRate rate;
        private long sampleStarted;
        private long orbitStart;
        private double fuelStart;

        PhysicsRun(ServerLevel level, AssembledShipEntity drop, AssembledShipEntity burn, TrialTickRate rate) {
            super(level.getServer());
            this.drop = drop;
            this.burn = burn;
            this.rate = rate;
            burn.activeFlight().requestStage();
        }

        @Override
        boolean update() {
            var tickRate = server.tickRateManager();
            if (!rate.owns(tickRate.tickrate()) || tickRate.isFrozen() || tickRate.isSprinting()
                    || drop.isRemoved() || burn.isRemoved()) {
                LOGGER.warn("WARP428 physics interrupted");
                return true;
            }
            var dropping = drop.activeFlight();
            var burning = burn.activeFlight();
            long orbitTick = OrbitalSavedData.get(server).orbitTicks();
            if (sampleStarted == 0) {
                if (burn.activeStage() < 0) {
                    boolean timedOut = System.nanoTime() - started > 10_000_000_000L;
                    if (timedOut) {
                        LOGGER.warn("WARP428 physics engine failed to ignite");
                    }
                    return timedOut;
                }
                dropping.setMotion(new Motion(DROP, Vec3.ZERO, new Quaterniond(), Vec3.ZERO));
                burning.setMotion(new Motion(BURN, Vec3.ZERO, new Quaterniond(), Vec3.ZERO));
                fuelStart = burning.telemetry().fuel();
                burning.setThrottle(ThrottleMode.DIRECT, 0.5);
                sampleStarted = System.nanoTime();
                orbitStart = orbitTick;
                return false;
            }
            sample();
            if (ticks < SAMPLE_TICKS) {
                return false;
            }
            var free = dropping.motion();
            var powered = burning.motion();
            double fall = DROP.y - free.center().y;
            double deltaV = powered.velocity().subtract(free.velocity()).length();
            double fuel = fuelStart - burning.telemetry().fuel();
            LOGGER.info(String.format(Locale.ROOT,
                    "WARP428 physics tps=%.1f %s orbit_ticks=%d drop_m=%.6f delta_v=%.6f fuel_kg=%.6f",
                    rate.applied(), timing(sampleStarted), orbitTick - orbitStart, fall, deltaV, fuel));
            return true;
        }

        @Override
        void close() {
            var ticks = server.tickRateManager();
            float current = ticks.tickrate();
            float previous = rate.restore(current);
            if (previous != current) {
                ticks.setTickRate(previous);
            }
            drop.discard();
            burn.discard();
        }
    }

    private static final class AscentRun extends Run {
        private final ServerPlayer pilot;
        private final float requested;
        private boolean staged;

        AscentRun(ServerPlayer pilot, AssembledShipEntity ship) {
            super(pilot.serverLevel().getServer());
            this.pilot = pilot;
            requested = server.tickRateManager().tickrate();
            ship.activeFlight().holdAttitude(0, 0, 0);
            if (ship.activeStage() < 0) {
                ship.activeFlight().requestStage();
            }
            ship.activeFlight().setThrottle(ThrottleMode.DIRECT, 1);
            LOGGER.info("WARP428 ascent start tps={} nodes={} stages={}", requested,
                    ship.design().nodes().size(), ship.design().stageCount());
        }

        @Override
        boolean update() {
            sample();
            var ship = SableShipFlight.carriedShip(pilot);
            if (ship == null || !pilot.isAlive() || server.tickRateManager().tickrate() != requested) {
                LOGGER.warn("WARP428 ascent interrupted {}", timing(started));
                return true;
            }
            var flight = ship.activeFlight();
            if (OrbitalRegion.inSpace(pilot)) {
                flight.setThrottle(ThrottleMode.DIRECT, 0);
                LOGGER.info("WARP428 ascent orbit tps={} stage={} nodes={} {}", requested, ship.activeStage(),
                        ship.design().nodes().size(), timing(started));
                return true;
            }
            var state = flight.telemetry();
            if (!staged && state.stage() == 0 && state.altitude() >= 2_500) {
                staged = flight.requestStage();
                LOGGER.info("WARP428 ascent staging altitude={} velocity={}", state.altitude(), state.verticalSpeed());
            }
            if (ticks >= 3_600 || ticks > 200 && state.landed()) {
                flight.setThrottle(ThrottleMode.DIRECT, 0);
                LOGGER.warn("WARP428 ascent ended before orbit altitude={} {}", state.altitude(), timing(started));
                return true;
            }
            return false;
        }
    }
}
