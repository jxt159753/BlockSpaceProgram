package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Frame;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Mode;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dScreen.Type;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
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
    private static final int WARMUP = 80;
    private static final long[] INTERVAL = new long[240];
    private static final long[] MAP_CPU = new long[INTERVAL.length];
    private static final int[] OFFSETS = {0, 2, 4, 6, 8, 10};
    private static OrbitMap3dScreen probe;
    private static int stage;
    private static int frames;
    private static long previous;
    private static int waitedTicks;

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
        var texture = SurfaceMapClient.texture(OrbitalSystem.MOTHER_PLANET);
        if (texture == null) {
            if (++waitedTicks == 1_200) {
                LOGGER.error("Orbit map verification timed out waiting for the mother planet surface map");
                game.stop();
            }
            return;
        }
        game.options.enableVsync().set(false);
        game.options.framerateLimit().set(40);
        scale(game, 2);
        probe = new OrbitMap3dScreen(Mode.PICKING);
        game.setScreen(probe);
        LOGGER.info("Orbit map test: {}x{} limit={} vsync={} GL={} profile=0x{} renderer={}",
                game.getMainRenderTarget().viewWidth, game.getMainRenderTarget().viewHeight,
                game.options.framerateLimit().get(), game.options.enableVsync().get(),
                GL11.glGetString(GL11.GL_VERSION), Integer.toHexString(GL11.glGetInteger(GL32.GL_CONTEXT_PROFILE_MASK)),
                GL11.glGetString(GL11.GL_RENDERER));
        int bytes = 0;
        for (int width = texture.width(), height = width / 2; width > 0; width /= 2, height = Math.max(1, height / 2)) {
            bytes += width * height * 4;
        }
        LOGGER.info("Orbit map reuses surface texture id={} width={} rgba8_mip_bytes={} additional_texture_bytes=0",
                texture.id(), texture.width(), bytes);
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        if (probe == null || Minecraft.getInstance().screen != probe || probe.frame() == null || stage > 5) {
            return;
        }
        var game = Minecraft.getInstance();
        long now = System.nanoTime();
        int frameIndex = frames++ - WARMUP;
        if (stage == 4 && frameIndex >= 0) {
            INTERVAL[frameIndex] = now - previous;
            MAP_CPU[frameIndex] = probe.renderNanos;
        }
        previous = now;
        switch (stage) {
            case 0, 1 -> {
                if (frames == WARMUP) {
                    int guiScale = game.options.guiScale().get();
                    pick(probe.frame(), guiScale);
                    capture(game, "picking-" + guiScale);
                    if (stage == 0) {
                        scale(game, 3);
                    } else {
                        probe.show(Mode.TRANSFER);
                        scale(game, 2);
                    }
                    advance();
                }
            }
            case 2 -> {
                if (frames == WARMUP) {
                    for (var leg : probe.plan().legs()) {
                        LOGGER.info("Orbit map leg: body={} from_s={} to_s={} planned={} samples={}",
                                leg.center(), leg.from(), leg.to(), leg.planned(), leg.points().size());
                    }
                    capture(game, "transfer");
                    probe.focusGlobe(1, 310_000);
                    advance();
                }
            }
            case 3 -> {
                if (frames == WARMUP) {
                    capture(game, "flyby");
                    probe.show(Mode.LOAD);
                    advance();
                }
            }
            case 4 -> {
                if (frameIndex == INTERVAL.length - 1) {
                    Arrays.sort(INTERVAL);
                    Arrays.sort(MAP_CPU);
                    LOGGER.info("Orbit map load: bodies={} ships={} nodes={} strokes={} sample={} frame_ms_p50={} "
                                    + "frame_ms_p95={} frame_ms_max={} screen_cpu_ms_p50={} screen_cpu_ms_p95={}",
                            probe.frame().view.spheres().size(), probe.shipCount(), probe.plan().nodes().size(),
                            probe.frame().strokes.size(), INTERVAL.length, ms(INTERVAL, 50), ms(INTERVAL, 95),
                            ms(INTERVAL, 100), ms(MAP_CPU, 50), ms(MAP_CPU, 95));
                    capture(game, "load");
                    advance();
                }
            }
            case 5 -> {
                if (frames == WARMUP) {
                    game.stop();
                    advance();
                }
            }
            default -> {
            }
        }
    }

    private static void advance() {
        stage++;
        frames = 0;
    }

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
                guiScale, frame.view.width(), frame.view.height(), OrbitMap3dView.PICK_RADIUS, visible,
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
            if (offset <= OrbitMap3dView.PICK_RADIUS) {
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
