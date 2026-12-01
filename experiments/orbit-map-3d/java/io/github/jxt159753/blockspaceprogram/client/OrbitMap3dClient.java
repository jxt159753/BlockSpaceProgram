package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Frame;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Mode;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Type;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL32;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
final class OrbitMap3dClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean VERIFY = Boolean.getBoolean("bsp.orbitMap3d.verify");
    private static final boolean VERIFY_RELOAD = Boolean.getBoolean("bsp.orbitMap3d.verifyReload");
    private static final int WARMUP = 80;
    private static final long[] INTERVAL = new long[240];
    private static final long[] MAP_CPU = new long[INTERVAL.length];
    private static final int[] OFFSETS = {0, 2, 4, 6, 8, 10};
    private static OrbitMap3dScreen probe;
    private static Stage stage = Stage.PICKING_2;
    private static int frames;
    private static long previous;
    private static int waitedTicks;
    private static float cloudBefore;

    @SubscribeEvent
    public static void registerCommand(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_orbit_map_3d").executes(context -> {
            Minecraft.getInstance().setScreen(new OrbitMap3dScreen(Mode.TRANSFER));
            return 1;
        }));
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (!VERIFY || probe != null || game.player == null || game.screen != null) {
            return;
        }
        if (!ClientOrbitalState.hasClock()) {
            if (++waitedTicks == 1_200) {
                LOGGER.error("Orbit map verification timed out waiting for the orbital clock");
                game.stop();
            }
            return;
        }
        game.options.enableVsync().set(false);
        game.options.framerateLimit().set(40);
        scale(game, 2);
        probe = new OrbitMap3dScreen(Mode.PICKING);
        game.setScreen(probe);
        LOGGER.info("Orbit map test: {}x{} limit={} vsync={} GL={} profile=0x{} renderer={} iris_active={}",
                game.getMainRenderTarget().viewWidth, game.getMainRenderTarget().viewHeight,
                game.options.framerateLimit().get(), game.options.enableVsync().get(),
                GL11.glGetString(GL11.GL_VERSION), Integer.toHexString(GL11.glGetInteger(GL32.GL_CONTEXT_PROFILE_MASK)),
                GL11.glGetString(GL11.GL_RENDERER), BlockSpaceProgram.isIrisShaderPackInUse());
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        var game = Minecraft.getInstance();
        if (probe == null || stage == Stage.DONE || game.level == null) {
            return;
        }
        long now = System.nanoTime();
        int frameIndex = frames++ - WARMUP;
        if ((stage == Stage.LOAD || stage == Stage.BASELINE) && frameIndex >= 0) {
            INTERVAL[frameIndex] = now - previous;
            if (stage == Stage.LOAD) {
                MAP_CPU[frameIndex] = probe.renderNanos;
            }
        }
        previous = now;
        switch (stage) {
            case PICKING_2, PICKING_3 -> {
                if (frames == (stage == Stage.PICKING_2 ? 480 : WARMUP)) {
                    int guiScale = game.options.guiScale().get();
                    pick(probe.frame(), guiScale);
                    capture(game, "picking-" + guiScale);
                    if (stage == Stage.PICKING_2) {
                        scale(game, 3);
                        advance(Stage.PICKING_3);
                    } else {
                        probe.show(Mode.TRANSFER);
                        scale(game, 2);
                        advance(Stage.TRANSFER);
                    }
                }
            }
            case TRANSFER -> {
                if (frames == WARMUP) {
                    for (var leg : probe.plan().legs()) {
                        LOGGER.info("Orbit map leg: body={} from_s={} to_s={} planned={} samples={}",
                                leg.center(), leg.from(), leg.to(), leg.planned(), leg.points().size());
                    }
                    capture(game, "transfer");
                    probe.focusGlobe(1, 310_000);
                    advance(Stage.FLYBY);
                }
            }
            case FLYBY -> {
                if (frames == WARMUP) {
                    capture(game, "flyby");
                    probe.show(Mode.LOAD);
                    advance(Stage.LOAD);
                }
            }
            case LOAD -> {
                if (frameIndex == INTERVAL.length - 1) {
                    Arrays.sort(INTERVAL);
                    Arrays.sort(MAP_CPU);
                    var frame = probe.frame();
                    LOGGER.info("Orbit map load: bodies={} ships={} nodes={} strokes={} overview={} secondary_tracks={} "
                                    + "labels={} label_overlaps={} sample={} frame_ms_p50={} frame_ms_p95={} frame_ms_max={} "
                                    + "screen_cpu_ms_p50={} screen_cpu_ms_p95={}",
                            probe.frame().view.spheres().size(), probe.shipCount(), probe.plan().nodes().size(),
                            frame.strokes.size(), frame.overview, frame.secondaryTracks, frame.labels.size(),
                            labelOverlaps(frame), INTERVAL.length, ms(INTERVAL, 50), ms(INTERVAL, 95), ms(INTERVAL, 100),
                            ms(MAP_CPU, 50), ms(MAP_CPU, 95));
                    logCamera(game, "load");
                    capture(game, "load");
                    closeMap(game);
                    advance(Stage.BASELINE);
                }
            }
            case BASELINE -> {
                if (frameIndex == INTERVAL.length - 1) {
                    Arrays.sort(INTERVAL);
                    LOGGER.info("Orbit map baseline: sample={} frame_ms_p50={} frame_ms_p95={} frame_ms_max={}",
                            INTERVAL.length, ms(INTERVAL, 50), ms(INTERVAL, 95), ms(INTERVAL, 100));
                    logCamera(game, "baseline");
                    if (VERIFY_RELOAD) {
                        prepareReload(game);
                        advance(Stage.SKY_BEFORE);
                    } else {
                        advance(Stage.FINISH);
                    }
                }
            }
            case SKY_BEFORE -> {
                if (frames == 240) {
                    if (game.player.getY() < 199_000) {
                        LOGGER.error("Orbit map reload probe did not reach the sky camera. Verify operator permissions");
                        advance(Stage.FINISH);
                        return;
                    }
                    logCamera(game, "sky before");
                    capture(game, "cloud-sky-before");
                    probe.show(Mode.PICKING);
                    probe.focusDaySide();
                    game.setScreen(probe);
                    advance(Stage.MAP_BEFORE);
                }
            }
            case MAP_BEFORE -> {
                if (frames == WARMUP) {
                    cloudBefore = cloudOpacity();
                    capture(game, "cloud-map-before");
                    LOGGER.info("Orbit map reload ready: cloud_opacity={}; change the data pack and run /reload", cloudBefore);
                    advance(Stage.RELOAD_WAIT);
                }
            }
            case RELOAD_WAIT -> {
                float cloudAfter = cloudOpacity();
                if (cloudAfter != cloudBefore) {
                    LOGGER.info("Orbit map appearance after /reload: cloud_opacity {} -> {}", cloudBefore, cloudAfter);
                    capture(game, "cloud-map-after");
                    closeMap(game);
                    advance(Stage.SKY_AFTER);
                } else if (frames == 12_000) {
                    LOGGER.error("Orbit map reload probe timed out without a new appearance");
                    advance(Stage.FINISH);
                }
            }
            case SKY_AFTER -> {
                if (frames == WARMUP) {
                    logCamera(game, "sky after");
                    capture(game, "cloud-sky-after");
                    advance(Stage.FINISH);
                }
            }
            case FINISH -> {
                if (frames == WARMUP) {
                    game.stop();
                    advance(Stage.DONE);
                }
            }
            case DONE -> {
            }
        }
    }

    private static int labelOverlaps(Frame frame) {
        int overlaps = 0;
        for (int i = 0; i < frame.labels.size(); i++) {
            for (int j = i + 1; j < frame.labels.size(); j++) {
                if (frame.labels.get(i).bounds().overlaps(frame.labels.get(j).bounds())) {
                    overlaps++;
                }
            }
        }
        return overlaps;
    }

    private static void prepareReload(Minecraft game) {
        var dimension = OrbitalSystem.MOTHER_PLANET;
        var planet = PlanetFlightProperties.clientIn(dimension);
        var system = ClientOrbitalState.system();
        var body = system.body(dimension);
        var position = PlanetFrame.atOrbit(system, body, planet.seaLevel(),
                PlanetSkyProjection.SUN_DIRECTION.scale(body.radius() + 200_000.0),
                ClientOrbitalState.orbitSeconds(0)).dimensionPosition();
        game.options.hideGui = true;
        game.player.connection.sendCommand("gamemode spectator");
        game.player.connection.sendCommand("execute in minecraft:overworld run tp @s " + position.x + " "
                + position.y + " " + position.z + " 0 90");
    }

    private static float cloudOpacity() {
        return PlanetSkyClient.appearance(OrbitalSystem.MOTHER_PLANET).cloudOpacity();
    }

    private static void logCamera(Minecraft game, String scene) {
        var camera = game.gameRenderer.getMainCamera();
        LOGGER.info("Orbit map camera {}: {} yaw={} pitch={}", scene, camera.getPosition(), camera.getYRot(), camera.getXRot());
    }

    private static void closeMap(Minecraft game) {
        game.setScreen(null);
        game.mouseHandler.releaseMouse();
    }

    private static void advance(Stage next) {
        stage = next;
        frames = 0;
    }

    private enum Stage { PICKING_2, PICKING_3, TRANSFER, FLYBY, LOAD, BASELINE, SKY_BEFORE, MAP_BEFORE, RELOAD_WAIT,
                         SKY_AFTER, FINISH, DONE }

    private static void scale(Minecraft game, int scale) {
        game.options.guiScale().set(scale);
        game.resizeDisplay();
    }

    private static void capture(Minecraft game, String name) {
        String renderer = ModList.get().isLoaded("iris") ? "iris" : "vanilla";
        Screenshot.grab(game.gameDirectory, renderer + "-" + name + ".png", game.getMainRenderTarget(),
                message -> LOGGER.info("Orbit map screenshot: {}", message.getString()));
    }

    private static double ms(long[] sample, int percentile) {
        int index = (sample.length * percentile + 99) / 100 - 1;
        return sample[index] / 1e6;
    }

    private static void pick(Frame frame, int guiScale) {
        var tracks = new Picks();
        for (int i = 2; i < frame.tracks.size(); i += 7) {
            var segment = frame.tracks.get(i).segment();
            var middle = segment.at(0.5);
            if (!frame.view.contains(middle) || frame.view.hidden(middle)) {
                continue;
            }
            double dx = segment.b().x() - segment.a().x();
            double dy = segment.b().y() - segment.a().y();
            double length = Math.hypot(dx, dy);
            if (length > 0) {
                tracks.sample(frame, Type.PATH, -1, middle.x(), middle.y(), -dy / length, dx / length);
            }
        }
        var handles = new Picks();
        int visible = 0;
        for (var mark : frame.marks) {
            if (mark.hit().type() == Type.HANDLE) {
                visible++;
                handles.sample(frame, Type.HANDLE, mark.hit().index(), mark.point().x(), mark.point().y(), 1, 0);
                handles.sample(frame, Type.HANDLE, mark.hit().index(), mark.point().x(), mark.point().y(), 0, 1);
            }
        }
        LOGGER.info("Orbit map picking: gui={} viewport={}x{} tolerance_px={} handles={} path_hits={} path_misses={} "
                        + "handle_hits={} handle_misses={}",
                guiScale, frame.view.width(), frame.view.height(), OrbitalMapViewport.PICK_RADIUS, visible,
                tracks.hits(), tracks.misses(), handles.hits(), handles.misses());
    }

    private static final class Picks {
        private int hits;
        private int expectedHits;
        private int misses;
        private int expectedMisses;

        void sample(Frame frame, Type target, int index, double x, double y, double dx, double dy) {
            for (int offset : OFFSETS) {
                measure(frame, target, index, x + dx * offset, y + dy * offset, offset);
                if (offset != 0) {
                    measure(frame, target, index, x - dx * offset, y - dy * offset, offset);
                }
            }
        }

        private void measure(Frame frame, Type target, int index, double x, double y, int offset) {
            var hit = frame.pick(frame.mouseX(x), frame.mouseY(y), true);
            boolean found = hit != null && hit.type() == target && (index == -1 || hit.index() == index);
            if (offset <= OrbitalMapViewport.PICK_RADIUS) {
                expectedHits++;
                if (found) {
                    hits++;
                }
            } else {
                expectedMisses++;
                if (hit == null || hit.type() == Type.GLOBE) {
                    misses++;
                }
            }
        }

        String hits() {
            return hits + "/" + expectedHits;
        }

        String misses() {
            return misses + "/" + expectedMisses;
        }
    }
}
