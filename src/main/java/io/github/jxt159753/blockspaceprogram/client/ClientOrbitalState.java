package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.ShipNameNetworking.Name;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Plan;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private static final Map<UUID, String> SHIP_NAMES = new HashMap<>();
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

    static String shipName(UUID id) {
        return SHIP_NAMES.getOrDefault(id, "");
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
            SHIP_NAMES.remove(id);
        }
    }

    public static void receiveShipNames(List<Name> names) {
        for (var name : names) {
            if (SHIPS.containsKey(name.id()) && !name.text().isEmpty()) {
                SHIP_NAMES.put(name.id(), name.text());
            } else {
                SHIP_NAMES.remove(name.id());
            }
        }
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        SHIPS.clear();
        SHIP_NAMES.clear();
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
        private final Map<Burn, NodeState> states = new HashMap<>();
        private final Map<Burn, Plan> executions = new HashMap<>();
        // Expired nodes stay at their last predicted position even if the map was closed when time passed.
        private final Map<Burn, NodePosition> positions = new HashMap<>();

        List<Burn> burns() {
            return burns;
        }

        List<Burn> pendingBurns() {
            return burns.stream().filter(burn -> !completed(burn)).toList();
        }

        void setBurns(List<Burn> next, @Nullable Burn previous, @Nullable Burn replacement) {
            if (previous != null) {
                var state = states.remove(previous);
                if (state != null && replacement != null) {
                    // A new time replaces the server's guidance, but keeps this node's outcome and attempt.
                    if (previous.seconds() != replacement.seconds() && !isOutcome(state.phase())) {
                        state = new NodeState(state.automatic(), state.attempted(), Phase.NONE);
                    }
                    states.put(replacement, state);
                }
            }
            burns = OrbitalMapForecast.chronological(next);
            positions.keySet().retainAll(burns);
            states.keySet().retainAll(burns);
            executions.keySet().retainAll(burns);
        }

        @Nullable
        Burn nextBurn(double now) {
            Burn manualFallback = null;
            for (var burn : burns) {
                if (burn.seconds() < now || completed(burn)) {
                    continue;
                }
                if (!isOutcome(phase(burn))) {
                    return burn;
                }
                // An ended attempt can still guide a manual burn when it is the only remaining plan.
                if (manualFallback == null) {
                    manualFallback = burn;
                }
            }
            return manualFallback;
        }

        boolean automatic(Burn burn) {
            return state(burn).automatic();
        }

        boolean canIgniteAutomatically(Burn burn) {
            var state = state(burn);
            return state.automatic() && !state.attempted();
        }

        boolean canToggleAutomatic(Burn burn) {
            return burns.contains(burn) && !state(burn).attempted();
        }

        void toggleAutomatic(Burn burn) {
            if (canToggleAutomatic(burn)) {
                states.put(burn, new NodeState(!automatic(burn), false, Phase.NONE));
            }
        }

        void recordPhase(Burn burn, Phase phase) {
            var state = state(burn);
            boolean outcome = isOutcome(phase);
            boolean burning = phase == Phase.BURNING || phase == Phase.TAPERING || phase == Phase.MANUAL_RCS;
            if (burns.contains(burn) && state.phase() != Phase.COMPLETE
                    && (outcome || burning || !isOutcome(state.phase()))) {
                // Manual continuation can advance the phase without making another automatic ignition available.
                states.put(burn, new NodeState(state.automatic(), state.attempted() || burning || outcome, phase));
            }
        }

        void recordExecution(Burn burn, Plan execution) {
            if (burns.contains(burn)) {
                executions.put(burn, execution);
            }
        }

        @Nullable Plan execution(Burn burn) {
            return executions.get(burn);
        }

        boolean completed(Burn burn) {
            return state(burn).phase() == Phase.COMPLETE;
        }

        Phase phase(Burn burn) {
            var phase = state(burn).phase();
            return switch (phase) {
                case NONE, WAITING -> canIgniteAutomatically(burn) ? Phase.WAITING : Phase.NONE;
                default -> phase;
            };
        }

        Phase displayPhase(Burn burn, double now) {
            return burn.seconds() < now && canIgniteAutomatically(burn) ? Phase.MISSED : phase(burn);
        }

        static boolean isOutcome(Phase phase) {
            return switch (phase) {
                case COMPLETE, INTERRUPTED, MISSED, CANCELLED -> true;
                default -> false;
            };
        }

        private NodeState state(Burn burn) {
            return states.getOrDefault(burn, NodeState.DEFAULT);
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

        private record NodeState(boolean automatic, boolean attempted, Phase phase) {
            private static final NodeState DEFAULT = new NodeState(false, false, Phase.NONE);
        }
    }
}
