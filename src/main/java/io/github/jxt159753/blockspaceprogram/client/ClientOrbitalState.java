package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitElements;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalShipView;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/** The server's star system, last authoritative orbit time and current ship conics. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ClientOrbitalState {
    private static final Map<UUID, OrbitalShipView> SHIPS = new HashMap<>();
    private static final Map<UUID, ManeuverPlan> PLANS = new HashMap<>();
    private static OrbitalSystem system = OrbitalSystem.legacy();
    @Nullable private static OrbitalMapShip liveShip;
    @Nullable private static ClientLevel liveShipLevel;
    private static long orbitTicks;
    private static boolean hasClock;
    private static int elapsedTicks;
    private static int roundTripMillis;

    private ClientOrbitalState() {}

    public static OrbitalSystem system() {
        return system;
    }

    public static void receiveSystem(OrbitElements moonOrbit) {
        system = OrbitalSystem.withMoonOrbit(moonOrbit);
    }

    public static double orbitSeconds() {
        return orbitTicks / (double) OrbitalSavedData.TICKS_PER_SECOND;
    }

    public static boolean hasClock() {
        return hasClock;
    }

    public static double orbitSeconds(float partialTick) {
        double handoff = LiveShipHandoff.orbitSeconds();
        if (!Double.isNaN(handoff)) {
            return handoff;
        }
        return hasClock ? interpolatedSeconds(orbitTicks, elapsedTicks, partialTick, roundTripMillis) : orbitSeconds();
    }

    static double interpolatedSeconds(long ticks, int elapsed, float partialTick, int pingMillis) {
        int ticksPerSecond = OrbitalSavedData.TICKS_PER_SECOND;
        double sinceSample = Math.clamp(elapsed + (double) partialTick, 0, ticksPerSecond);
        double transit = Math.clamp(pingMillis / 2000.0 * ticksPerSecond, 0, ticksPerSecond);
        return (ticks + sinceSample + transit) / ticksPerSecond;
    }

    public static Map<UUID, OrbitalShipView> ships() {
        return Collections.unmodifiableMap(SHIPS);
    }

    @Nullable
    static OrbitalMapShip liveShip() {
        return liveShip;
    }

    @Nullable
    static ClientLevel liveShipLevel() {
        return liveShipLevel;
    }

    static ManeuverPlan maneuverPlan(UUID ship) {
        return PLANS.computeIfAbsent(ship, ignored -> new ManeuverPlan());
    }

    static void moveManeuverPlan(UUID from, UUID to) {
        var plan = PLANS.remove(from);
        if (plan != null) {
            PLANS.put(to, plan);
        }
    }

    public static void receiveTrajectory(Optional<FlightTrajectory> sample) {
        var flight = sample.orElse(null);
        if (flight != null) {
            LiveShipHandoff.sampleClock(flight.orbitTicks(), flight.ship());
        }
        var body = flight == null ? null : system.findBody(flight.center());
        liveShip = body == null ? null : OrbitalMapShip.live(system, body, flight);
        var game = Minecraft.getInstance();
        liveShipLevel = game == null || liveShip == null ? null : game.level;
    }

    public static void receiveClock(long ticks) {
        LiveShipHandoff.sampleClock(ticks, null);
        orbitTicks = ticks;
        hasClock = true;
        elapsedTicks = 0;
        var minecraft = Minecraft.getInstance();
        var player = minecraft == null ? null : minecraft.player;
        var info = player == null ? null : player.connection.getPlayerInfo(player.getUUID());
        roundTripMillis = info == null ? 0 : info.getLatency();
    }

    @SubscribeEvent
    public static void tickClock(ClientTickEvent.Pre event) {
        // The orbital clock is shared across dimensions, including during a client-level replacement.
        if (hasClock && elapsedTicks < OrbitalSavedData.TICKS_PER_SECOND && !Minecraft.getInstance().isPaused()) {
            elapsedTicks++;
        }
    }

    public static void receiveShip(UUID id, Optional<OrbitalShipView> ship) {
        if (ship.isPresent()) {
            SHIPS.put(id, ship.get());
        } else {
            SHIPS.remove(id);
        }
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        SHIPS.clear();
        PLANS.clear();
        liveShip = null;
        liveShipLevel = null;
        system = OrbitalSystem.legacy();
        orbitTicks = 0;
        hasClock = false;
        elapsedTicks = 0;
        roundTripMillis = 0;
    }

    static final class ManeuverPlan {
        private List<Burn> burns = List.of();
        private final Set<Burn> automatic = new HashSet<>();
        private final Set<Burn> automaticAttempts = new HashSet<>();
        private final Set<Burn> completed = new HashSet<>();
        // Expired nodes stay at their last predicted position even if the map was closed when time passed.
        private final Map<Burn, NodePosition> positions = new HashMap<>();

        List<Burn> burns() {
            return burns;
        }

        List<Burn> pendingBurns() {
            return burns.stream().filter(burn -> !completed(burn)).toList();
        }

        void setBurns(List<Burn> next, @Nullable Burn previous, @Nullable Burn replacement) {
            if (previous != null && automatic.remove(previous) && replacement != null) {
                automatic.add(replacement);
            }
            if (previous != null && automaticAttempts.remove(previous) && replacement != null) {
                automaticAttempts.add(replacement);
            }
            burns = OrbitalMapForecast.chronological(next);
            positions.keySet().retainAll(burns);
            automatic.retainAll(burns);
            automaticAttempts.retainAll(burns);
            completed.retainAll(burns);
        }

        boolean automatic(Burn burn) {
            return automatic.contains(burn);
        }

        boolean canIgniteAutomatically(Burn burn) {
            return automatic(burn) && !automaticAttempts.contains(burn);
        }

        void markAutomaticAttempt(Burn burn) {
            if (automatic(burn)) {
                automaticAttempts.add(burn);
            }
        }

        void toggleAutomatic(Burn burn) {
            if (!automatic.remove(burn)) {
                automatic.add(burn);
            }
        }

        boolean completed(Burn burn) {
            return completed.contains(burn);
        }

        void markCompleted(Burn burn) {
            completed.add(burn);
        }

        @Nullable
        NodePosition lastPosition(Burn burn) {
            return positions.get(burn);
        }

        void rememberPositions(OrbitalMapForecast<ResourceLocation> forecast) {
            for (var node : forecast.nodes()) {
                positions.put(node.burn(), new NodePosition(node.position(), node.center(), node.centerFrom()));
            }
        }

        record NodePosition(OrbitVector absolute, ResourceLocation center, double centerFrom) {}
    }
}
