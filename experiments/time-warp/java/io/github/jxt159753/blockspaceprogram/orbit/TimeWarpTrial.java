package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.TimeWarpFixtures;
import io.github.jxt159753.blockspaceprogram.experiment.timewarp.mixin.OrbitalTimeWarpAccess;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class TimeWarpTrial {
    private static final String MESSAGE = "time_warp_trial.blockspaceprogram.";
    private static final int GROUND_RATE = 1_000;
    private static final int GROUND_SECONDS = 3_600;
    private static final Map<MinecraftServer, Session> SESSIONS = new ConcurrentHashMap<>();

    private TimeWarpTrial() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_warp_trial")
                .requires(source -> source.getEntity() instanceof ServerPlayer player && OrbitalTimeWarp.canUse(player))
                .then(Commands.literal("rate").then(Commands.argument("multiplier", IntegerArgumentType.integer(1, 4))
                        .executes(context -> rate(context.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(context, "multiplier")))))
                .then(Commands.literal("ground").executes(context -> ground(context.getSource().getPlayerOrException())))
                .then(Commands.literal("stop").executes(context -> stop(context.getSource()))));
    }

    @Nullable
    public static Status status(MinecraftServer server) {
        var session = SESSIONS.get(server);
        return session == null ? null : session.status;
    }

    private static int rate(ServerPlayer player, int multiplier) {
        var server = player.serverLevel().getServer();
        var old = SESSIONS.get(server);
        if (multiplier == 1) {
            return stop(player.createCommandSourceStack());
        }
        var ticks = server.tickRateManager();
        if (ticks.isFrozen() || ticks.isSprinting() || railWarpRunning(server) && (old == null || old.ground == null)) {
            player.sendSystemMessage(message("busy"));
            return 0;
        }
        if (old != null && old.ground != null) {
            end(server);
            old = null;
        }
        var rate = TrialTickRate.apply(old == null ? null : old.rate, ticks.tickrate(), multiplier);
        ticks.setTickRate(rate.applied());
        SESSIONS.put(server, new Session(player, multiplier, rate, null));
        player.sendSystemMessage(message("rate", multiplier, rate.applied()));
        return multiplier;
    }

    private static int ground(ServerPlayer player) {
        var level = player.serverLevel();
        var server = level.getServer();
        var space = server.getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        var ticks = server.tickRateManager();
        if (!ModList.get().isLoaded("sable") || space == null || level == space || !TimeWarpFixtures.canWarpOnGround(player)) {
            player.sendSystemMessage(message("ground_unavailable"));
            return 0;
        }
        if (ticks.isFrozen() || ticks.isSprinting() || railWarpRunning(server)) {
            player.sendSystemMessage(message("busy"));
            return 0;
        }
        end(server);
        var data = OrbitalSavedData.get(server);
        long start = data.orbitTicks();
        var warp = OrbitalRegion.get(server).timeWarp();
        var access = (OrbitalTimeWarpAccess) (Object) warp;
        int gear = Arrays.binarySearch(OrbitalTimeWarpAccess.bspTrialRates(), GROUND_RATE);
        double target = Math.nextDown(data.orbitSeconds() + GROUND_SECONDS);
        if (gear < 0 || warp.warpTo(space, data, player, target)
                != OrbitalFlightControl.WarpResult.STARTED) {
            player.sendSystemMessage(message("ground_unavailable"));
            return 0;
        }
        // Keep the real target, forecasts and stopping rules. Select a slower gear for the ground trial.
        access.bspTrialSetGear(gear);
        var ground = new Ground(level, space, warp, gear, start, TimeWarpFixtures.pause(level));
        SESSIONS.put(server, new Session(player, GROUND_RATE, null, ground));
        player.sendSystemMessage(message("ground_started", GROUND_RATE, GROUND_SECONDS));
        return 1;
    }

    private static boolean railWarpRunning(MinecraftServer server) {
        var warp = OrbitalRegion.get(server).timeWarp();
        return ((OrbitalTimeWarpAccess) (Object) warp).bspTrialGear() != 0;
    }

    private static int stop(CommandSourceStack source) {
        end(source.getServer());
        source.sendSuccess(() -> message("stopped", source.getServer().tickRateManager().tickrate()), false);
        return 1;
    }

    private static void end(MinecraftServer server) {
        var session = SESSIONS.remove(server);
        if (session == null) {
            return;
        }
        if (session.rate != null) {
            var ticks = server.tickRateManager();
            float previous = session.rate.restore(ticks.tickrate());
            if (previous != ticks.tickrate()) {
                ticks.setTickRate(previous);
            }
        }
        if (session.ground != null) {
            session.ground.restore();
        }
    }

    @SubscribeEvent
    public static void beforeTick(ServerTickEvent.Pre event) {
        var server = event.getServer();
        var session = SESSIONS.get(server);
        if (session == null) {
            return;
        }
        var owner = server.getPlayerList().getPlayer(session.owner);
        var ticks = server.tickRateManager();
        if (owner == null || !owner.isAlive() || !OrbitalTimeWarp.canUse(owner) || ticks.isFrozen() || ticks.isSprinting()
                || session.rate != null && (!session.rate.owns(ticks.tickrate()) || railWarpRunning(server))
                || session.ground != null && (owner.serverLevel() != session.ground.level()
                        || !TimeWarpFixtures.canWarpOnGround(owner))) {
            end(server);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var session = SESSIONS.get(server);
        if (session == null) {
            return;
        }
        var data = OrbitalSavedData.get(server);
        if (session.ground != null && !session.ground.stillWarping()) {
            end(server);
            var owner = server.getPlayerList().getPlayer(session.owner);
            if (owner != null) {
                owner.sendSystemMessage(message("ground_ended", (data.orbitTicks() - session.ground.start())
                        / (double) OrbitalSavedData.TICKS_PER_SECOND));
            }
            return;
        }
        session.sample(data.orbitTicks());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        end(event.getServer());
    }

    public static Component message(String key, Object... args) {
        return Component.translatable(MESSAGE + key, args);
    }

    public record Status(int requested, double actual) {}

    private record Ground(ServerLevel level, ServerLevel space, OrbitalTimeWarp warp, int gear,
                          long start, Runnable restorePhysics) {
        boolean stillWarping() {
            return ((OrbitalTimeWarpAccess) (Object) warp).bspTrialGear() == gear;
        }

        void restore() {
            if (stillWarping()) {
                warp.reset(space);
            }
            restorePhysics.run();
        }
    }

    private static final class Session {
        private final UUID owner;
        @Nullable private final TrialTickRate rate;
        @Nullable private final Ground ground;
        private long lastOrbitalTick;
        private long lastSample = System.nanoTime();
        private volatile Status status;

        Session(ServerPlayer owner, int requested, @Nullable TrialTickRate rate, @Nullable Ground ground) {
            this.owner = owner.getUUID();
            this.rate = rate;
            this.ground = ground;
            lastOrbitalTick = OrbitalSavedData.get(owner.serverLevel().getServer()).orbitTicks();
            status = new Status(requested, Double.NaN);
        }

        void sample(long orbitTick) {
            long now = System.nanoTime();
            double wallSeconds = (now - lastSample) / 1e9;
            if (wallSeconds >= 1) {
                double elapsedInOrbit = (orbitTick - lastOrbitalTick) / (double) OrbitalSavedData.TICKS_PER_SECOND;
                status = new Status(status.requested(), elapsedInOrbit / wallSeconds);
                lastSample = now;
                lastOrbitalTick = orbitTick;
            }
        }
    }
}
