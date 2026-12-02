package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class HandoffClientTrace {
    private static final long WINDOW = 2_000_000_000L;
    private static final Deque<Frame> frames = new ArrayDeque<>();
    private static @Nullable HandoffClientTrace current;
    private static long previousFrame;
    private static @Nullable ViewSample previousView;
    private static final Field LIVE = field("active");
    private static final Field POSE = field("pose");
    private static final Field TRACKING = field("trackingAt");
    private static final Field MATCHED = field("matchedAt");
    private static final Field PRESENTED = field("presented");
    private static final Field SAMPLE_TICKS = field("sampleTicks");
    private final Handoff marker;
    private final long started = System.nanoTime();
    private final Map<String, Double> stages = new LinkedHashMap<>();
    private long end;
    private long longest;
    private @Nullable ViewSample before;
    private final ArrayList<String> samples = new ArrayList<>();
    private @Nullable ViewSample lastView;

    private HandoffClientTrace(Handoff marker) {
        this.marker = marker;
        before = previousView;
        lastView = before;
        samples.add("elapsed_ms,proxy,server_prediction_s,player_y,mounted,mouse_grabbed,hud,flight_loops,"
                + "eye_x,eye_y,eye_z,eye_delta,view_delta_deg,correction_blocks,correction_deg,sample_ticks,frame_ms,hud_lines"
                + poseColumns("estimate") + poseColumns("track") + poseColumns("actual") + poseColumns("shown"));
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

    public static boolean releaseFixtureHold() {
        return current == null || !Boolean.getBoolean("bsp.handoff.fixture")
                || System.nanoTime() - current.started >= Long.getLong("bsp.handoff.holdMillis", 0) * 1_000_000L;
    }

    public static void beforeLevelChange(ClientLevel level) {
        var trace = current;
        if (trace != null && tracks(level)) {
            trace.before = previousView;
            trace.lastView = previousView;
        }
    }

    public static boolean tracks(ClientLevel level) {
        return current != null && level.dimension().location().equals(current.marker.target());
    }

    @SubscribeEvent
    public static void afterWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !ModList.get().isLoaded("sable")
                || BlockSpaceProgram.isIrisShadowPass()) {
            return;
        }
        var game = Minecraft.getInstance();
        if (game.level == null || game.player == null) {
            return;
        }
        var trace = current;
        var camera = event.getCamera();
        var ship = SableShipRendering.cameraShip(game);
        var handoff = (LiveShipHandoff) value(LIVE, null);
        boolean proxy = LiveShipHandoff.proxyActive();
        var pose = proxy ? (HandoffMotion.Pose) value(POSE, handoff) : ship == null ? null
                : SableShipRendering.handoffPose(ship, camera.getPartialTickTime());
        if (pose != null) {
            var sample = new ViewSample(game.level.dimension().location(), PlanetSkyClient.orbitalViewIn(game.level),
                    pose, camera.getPosition(), new Quaterniond(camera.rotation()));
            if (trace != null && tracks(game.level)) {
                trace.record(game, sample, handoff, proxy, ship, camera.getPartialTickTime());
            }
            previousView = sample;
        }
        if (trace == null || !tracks(game.level)) {
            return;
        }
        note("world_frame");
        if (game.level.getEntity(trace.marker.entityId()) instanceof AssembledShipEntity destination
                && destination.getUUID().equals(trace.marker.ship())) {
            note("ship_entity");
            if (ModList.get().isLoaded("sable") && game.player != null) {
                if (SableShipSounds.frame(destination, game.player) != null) {
                    note("sable_finalized");
                }
                if (SableShipCamera.handoffReady(game, destination, trace.marker.seated())) {
                    note("crew_ready");
                }
            }
        }
        if (ClientOrbitalState.hasClock() && (!game.level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                || PlanetSkyClient.orbitalViewIn(game.level) != null)) {
            note("sky_ready");
        }
        if (!(game.screen instanceof ReceivingLevelScreen) || LiveShipHandoff.transparent(game.screen)) {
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
        previousView = null;
        frames.clear();
    }

    private void record(Minecraft game, ViewSample view, @Nullable LiveShipHandoff handoff, boolean proxy,
            @Nullable AssembledShipEntity ship, float partialTick) {
        var entity = game.level.getEntity(marker.entityId());
        var actual = entity instanceof AssembledShipEntity destination && destination.getUUID().equals(marker.ship())
                ? SableShipRendering.handoffPose(destination, partialTick) : null;
        var track = actual != null ? actual : handoff == null ? null : handoff.trackingPose(partialTick);
        double correction = actual == null ? -1 : view.ship().anchor().distance(actual.anchor());
        double angle = actual == null ? -1 : angle(view.ship().orientation(), actual.orientation());
        if (proxy && (long) value(TRACKING, handoff) != 0 && actual != null && ship != null) {
            note("proxy_match_started");
        }
        if (proxy && !stages.containsKey("proxy_frame")) {
            note("proxy_frame");
            if (before != null) {
                compareSky(before, view, LiveShipHandoff.orbitSeconds());
            }
        }
        if (!proxy && handoff != null && (long) value(MATCHED, handoff) != 0) {
            note("proxy_replaced");
        }
        var eye = view.relativeEye();
        var hud = ShipFlightClient.visibleHud(game, partialTick);
        String hudLines = hud == null ? "" : hud.lines().stream().map(Component::getString).collect(Collectors.joining(" | "));
        samples.add(String.format(Locale.ROOT,
                "%.3f,%b,%.5f,%.5f,%b,%b,%b,%b,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%d,%.3f,\"%s\"",
                (System.nanoTime() - started) / 1e6, proxy, handoff == null ? 0 : (double) value(PRESENTED, handoff),
                game.player.getY(), game.player.isPassenger(), game.mouseHandler.isMouseGrabbed(),
                hud != null, LiveShipHandoff.hasLoops(), eye.x(), eye.y(), eye.z(),
                lastView == null ? 0 : lastView.relativeEye().distance(eye),
                lastView == null ? 0 : angle(lastView.relativeView(), view.relativeView()), correction, angle,
                handoff == null ? -1 : (long) value(SAMPLE_TICKS, handoff), (System.nanoTime() - previousFrame) / 1e6,
                hudLines.replace("\"", "\"\""))
                + poseValues(handoff == null ? null : handoff.estimate()) + poseValues(track)
                + poseValues(actual) + poseValues(view.ship()));
        lastView = view;
    }

    private static String poseColumns(String name) {
        return "," + name + "_x," + name + "_y," + name + "_z," + name + "_qx," + name + "_qy," + name + "_qz," + name + "_qw";
    }

    private static String poseValues(@Nullable HandoffMotion.Pose pose) {
        if (pose == null) {
            return ",,,,,,,";
        }
        var anchor = pose.anchor();
        var q = pose.orientation();
        return String.format(Locale.ROOT, ",%.7f,%.7f,%.7f,%.9f,%.9f,%.9f,%.9f",
                anchor.x(), anchor.y(), anchor.z(), q.x(), q.y(), q.z(), q.w());
    }

    private void compareSky(ViewSample before, ViewSample after, double seconds) {
        var system = ClientOrbitalState.system();
        var oldEye = before.observer(seconds);
        var newEye = LiveShipHandoff.correctSky(after.observer(seconds));
        if (oldEye == null || newEye == null) {
            return;
        }
        for (var body : system.bodies()) {
            var center = system.bodyState(body.id(), seconds).position();
            Vec3 oldOffset = center.subtract(oldEye.position());
            Vec3 newOffset = center.subtract(newEye.position());
            var oldDirection = before.toCamera(oldEye.toLocal(oldOffset)).normalize();
            var newDirection = after.toCamera(newEye.toLocal(newOffset)).normalize();
            double direction = Math.toDegrees(oldDirection.angle(newDirection));
            double oldRadius = Math.asin(Math.min(1, body.radius() / oldOffset.length()));
            double newRadius = Math.asin(Math.min(1, body.radius() / newOffset.length()));
            HandoffExperiment.LOGGER.info("handoff326 sky marker_ns={} body={} direction_deg={} radius_delta_pct={}",
                    started, body.id(), direction, 100 * Math.abs(newRadius - oldRadius) / oldRadius);
        }
    }

    private static double angle(Quaterniondc first, Quaterniondc second) {
        var delta = new Quaterniond(first).conjugate().mul(second).normalize();
        return Math.toDegrees(2 * Math.atan2(Math.hypot(Math.hypot(delta.x, delta.y), delta.z), Math.abs(delta.w)));
    }

    private static Field field(String name) {
        try {
            var field = LiveShipHandoff.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Missing handoff sample " + name, error);
        }
    }

    private static Object value(Field field, @Nullable Object owner) {
        try {
            return field.get(owner);
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Could not read handoff sample " + field.getName(), error);
        }
    }

    private record ViewSample(ResourceLocation dimension, @Nullable OrbitalView orbitalView, HandoffMotion.Pose ship,
                              Vec3 eye, Quaterniond camera) {
        Vector3dc relativeEye() {
            return new Quaterniond(ship.orientation()).conjugate().transform(
                    LiveShipHandoff.vector(eye).sub(ship.anchor()));
        }

        Quaterniondc relativeView() {
            return new Quaterniond(ship.orientation()).conjugate().mul(camera);
        }

        Vector3d toCamera(Vec3 direction) {
            return camera.transformInverse(LiveShipHandoff.vector(direction));
        }

        @Nullable PlanetSkyProjection.Observer observer(double seconds) {
            var system = ClientOrbitalState.system();
            if (orbitalView != null) {
                return PlanetSkyProjection.inOrbit(system, orbitalView, eye, seconds);
            }
            var body = system.findBody(dimension);
            var properties = PlanetFlightProperties.clientIn(dimension);
            return body == null || properties == null ? null
                    : PlanetSkyProjection.onSurface(system, body, properties, eye, seconds);
        }
    }

    private void report() {
        if (samples.size() > 1) {
            var file = Minecraft.getInstance().gameDirectory.toPath().resolve("handoff326-" + started + ".csv");
            try {
                Files.write(file, samples);
            } catch (IOException error) {
                HandoffExperiment.LOGGER.warn("Could not write handoff frame samples", error);
            }
        }
        var values = stages.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + String.format(Locale.ROOT, "%.3f", entry.getValue())).toList();
        HandoffExperiment.LOGGER.info("handoff314 client mode={} ship={} target={} marker_ns={} longest_frame_ms={} {}",
                HandoffExperiment.MODE, marker.ship(), marker.target(), started,
                String.format(Locale.ROOT, "%.3f", longest / 1e6), values);
    }

    private record Frame(long finished, long duration) {}
}
