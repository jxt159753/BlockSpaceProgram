package io.github.jxt159753.bspascenthitches;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;

public final class AscentTrace {
    private static final int MAX_FRAMES = 262_144;
    private static final int MAX_TICKS = 36_000;

    public final AtomicInteger clientChunks = new AtomicInteger();
    public final AtomicInteger serverChunks = new AtomicInteger();
    private final List<Frame> frames = new ArrayList<>(16_384);
    private final List<Tick> ticks = new ArrayList<>(4_096);
    private final String name;
    private final UUID playerId;
    private final long origin;
    private final long serverThreadId = Thread.currentThread().threadId();
    private long renderThreadId;
    private boolean sealed;
    private int droppedFrames;
    private int droppedTicks;
    private ResourceLocation previousDimension;

    AscentTrace(String name, UUID playerId) {
        this.name = name;
        this.playerId = playerId;
        var clock = new TraceClock();
        clock.label = name;
        origin = System.nanoTime();
        clock.commit();
    }

    public void beginFrames() {
        synchronized (frames) {
            if (sealed) {
                return;
            }
            renderThreadId = Thread.currentThread().threadId();
            clientChunks.set(0);
        }
    }

    public void frame(long start, long end, boolean handoff) {
        int chunks = clientChunks.getAndSet(0);
        synchronized (frames) {
            if (sealed) {
                return;
            }
            if (frames.size() < MAX_FRAMES) {
                frames.add(new Frame(start - origin, end - origin, chunks, handoff));
            } else {
                droppedFrames++;
            }
        }
    }

    public void tick(MinecraftServer server, long start, long end) {
        int chunks = serverChunks.getAndSet(0);
        var player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        ResourceLocation dimension = player.level().dimension().location();
        boolean handoff = previousDimension != null && !dimension.equals(previousDimension);
        previousDimension = dimension;

        double altitude = Double.NaN;
        double speed = Double.NaN;
        float pressure = Float.NaN;
        float fuel = Float.NaN;
        int stage = -1;
        int throttle = 0;
        var ship = ModList.get().isLoaded("sable") ? SableShipFlight.carriedShip(player) : null;
        var flight = ship == null ? null : ship.activeFlight();
        if (flight != null) {
            var motion = flight.motion();
            var profile = PlanetFlightProperties.profile(dimension);
            if (profile != null) {
                altitude = motion.center().y - profile.flight().seaLevel();
                speed = motion.velocity().length();
            } else {
                var view = OrbitalRegion.viewFor(player);
                if (view != null) {
                    var data = OrbitalSavedData.get(server);
                    var relative = data.system().relativeState(view.reference(), data.orbitSeconds());
                    var position = relative.position().add(OrbitalRegion.toInertial(motion.center().subtract(view.origin())));
                    altitude = position.length() - data.system().body(view.reference().center()).radius();
                    speed = relative.velocity().add(OrbitalRegion.toInertial(motion.velocity())).length();
                }
            }
            stage = ship.activeStage();
            throttle = ship.throttle();
            pressure = ship.dynamicPressure();
            fuel = ship.fuel();
        }
        if (ticks.size() < MAX_TICKS) {
            ticks.add(new Tick(start - origin, end - origin, chunks, handoff, dimension, altitude, speed, pressure,
                    fuel, stage, throttle));
        } else {
            droppedTicks++;
        }
    }

    Path write() throws IOException {
        synchronized (frames) {
            sealed = true;
        }
        Path directory = Files.createTempDirectory(Files.createDirectories(Path.of("ascent-hitches")), name + "-");
        try (var file = Files.newBufferedWriter(directory.resolve("frames.csv"), StandardOpenOption.CREATE_NEW)) {
            file.write("start_ns,end_ns,new_client_chunks,handoff\n");
            for (var sample : frames) {
                file.write(sample.start + "," + sample.end + "," + sample.chunks + "," + sample.handoff + "\n");
            }
        }
        try (var file = Files.newBufferedWriter(directory.resolve("ticks.csv"), StandardOpenOption.CREATE_NEW)) {
            file.write("start_ns,end_ns,new_server_chunks,handoff,dimension,altitude_m,speed_m_s,dynamic_pressure_pa,"
                    + "fuel_kg,stage,throttle_percent\n");
            for (var sample : ticks) {
                file.write(sample.start + "," + sample.end + "," + sample.chunks + "," + sample.handoff + ","
                        + sample.dimension + "," + sample.altitude + "," + sample.speed + "," + sample.pressure + ","
                        + sample.fuel + "," + sample.stage + "," + sample.throttle + "\n");
            }
        }
        Files.writeString(directory.resolve("capture.properties"),
                "label=" + name + "\nrender_thread_id=" + renderThreadId + "\nserver_thread_id=" + serverThreadId
                        + "\ndropped_frames=" + droppedFrames + "\ndropped_ticks=" + droppedTicks + "\n",
                StandardOpenOption.CREATE_NEW);
        return directory.toAbsolutePath();
    }

    @Name("bsp.AscentClock")
    @StackTrace(false)
    static final class TraceClock extends Event {
        public String label;
    }

    private record Frame(long start, long end, int chunks, boolean handoff) {}

    private record Tick(long start, long end, int chunks, boolean handoff, ResourceLocation dimension, double altitude,
            double speed, float pressure, float fuel, int stage, int throttle) {}
}
