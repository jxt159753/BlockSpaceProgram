package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class HandoffClientTrace {
    private static final long WINDOW = 2_000_000_000L;
    private static final Deque<Frame> frames = new ArrayDeque<>();
    private static @Nullable HandoffClientTrace current;
    private static long previousFrame;
    private final Handoff marker;
    private final long started = System.nanoTime();
    private final Map<String, Double> stages = new LinkedHashMap<>();
    private long end;
    private long longest;

    private HandoffClientTrace(Handoff marker) {
        this.marker = marker;
        for (var frame : frames) {
            longest = Math.max(longest, frame.duration());
        }
    }

    public static void begin(Handoff marker) {
        var game = Minecraft.getInstance();
        if (game.level == null || game.level.dimension().location().equals(marker.target())) {
            return;
        }
        if (current != null) {
            current.report();
        }
        current = new HandoffClientTrace(marker);
    }

    public static void note(String name) {
        var trace = current;
        if (trace != null) {
            trace.stages.putIfAbsent(name, (System.nanoTime() - trace.started) / 1e6);
        }
    }

    public static void duration(String name, long start) {
        var trace = current;
        if (trace != null) {
            trace.stages.putIfAbsent(name, (System.nanoTime() - start) / 1e6);
        }
    }

    public static boolean tracks(ClientLevel level) {
        return current != null && level.dimension().location().equals(current.marker.target());
    }

    @SubscribeEvent
    public static void afterWorld(RenderLevelStageEvent event) {
        var trace = current;
        if (trace == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        var game = Minecraft.getInstance();
        if (game.level == null || !tracks(game.level)) {
            return;
        }
        note("world_frame");
        if (game.level.getEntity(trace.marker.entityId()) instanceof AssembledShipEntity ship
                && ship.getUUID().equals(trace.marker.ship())) {
            note("ship_entity");
            if (ModList.get().isLoaded("sable") && game.player != null) {
                if (SableShipSounds.frame(ship, game.player) != null) {
                    note("sable_finalized");
                }
                if (SableShipCamera.handoffReady(game, ship, trace.marker.seated())) {
                    note("crew_ready");
                }
            }
        }
        if (ClientOrbitalState.hasClock() && (!game.level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                || PlanetSkyClient.orbitalViewIn(game.level) != null)) {
            note("sky_ready");
        }
        if (!(game.screen instanceof ReceivingLevelScreen) || LiveHandoff.isLoadingScreen(game.screen)) {
            note("uncovered_frame");
            if (!(game.screen instanceof ReceivingLevelScreen) && trace.end == 0) {
                trace.end = System.nanoTime() + WINDOW;
            }
        }
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        long now = System.nanoTime();
        if (previousFrame != 0) {
            var frame = new Frame(now, now - previousFrame);
            frames.addLast(frame);
            while (frames.peekFirst().finished() < now - WINDOW) {
                frames.removeFirst();
            }
            if (current != null) {
                current.longest = Math.max(current.longest, frame.duration());
            }
        }
        previousFrame = now;
        if (current != null && (current.end != 0 && now >= current.end || now - current.started >= 32_000_000_000L)) {
            current.report();
            current = null;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (current != null) {
            current.report();
            current = null;
        }
        previousFrame = 0;
        frames.clear();
    }

    private void report() {
        var values = stages.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + String.format(Locale.ROOT, "%.3f", entry.getValue())).toList();
        HandoffExperiment.LOGGER.info("handoff314 client mode={} ship={} target={} marker_ns={} longest_frame_ms={} {}",
                HandoffExperiment.MODE, marker.ship(), marker.target(), started,
                String.format(Locale.ROOT, "%.3f", longest / 1e6), values);
    }

    private record Frame(long finished, long duration) {}
}
