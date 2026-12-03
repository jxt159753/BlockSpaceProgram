package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ManeuverAttitude;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverBudget;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Execution;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Guidance for the current pilot's local plan, independent of whether the map is open. */
final class ClientManeuver {
    private static final String TEXT = "flight.blockspaceprogram.maneuver.";
    @Nullable private static ClientManeuver active;

    private final AssembledShipEntity ship;
    @Nullable private Burn node;
    @Nullable private Execution execution;
    @Nullable private OrbitalMapShip plannedFrom;
    @Nullable private FuelTransfer.Reading fuel;
    @Nullable private Vec3 direction;
    @Nullable private Burn sent;
    private double ignition = Double.NaN;
    private double remaining = Double.NaN;
    private double initialDeltaV = Double.NaN;
    private boolean startedBurn;
    private boolean deleted;
    private int ticks;
    private int lastSent;

    private ClientManeuver(AssembledShipEntity ship) {
        this.ship = ship;
    }

    static void tick(Minecraft game, @Nullable AssembledShipEntity ship) {
        if (ship == null || !ModList.get().isLoaded("sable")) {
            active = null;
            return;
        }
        if (active == null || active.ship != ship) {
            active = new ClientManeuver(ship);
        }
        active.update(game);
    }

    static void nodeDeleted(UUID ship, Burn node) {
        if (active != null && active.ship.getUUID().equals(ship) && node.equals(active.sent)) {
            active.deleted = true;
        }
    }

    static void receiveFuel(FuelTransferNetworking.Snapshot snapshot) {
        if (active != null && active.ship.getId() == snapshot.shipId()) {
            active.fuel = snapshot.reading();
            active.plannedFrom = null;
        }
    }

    private void update(Minecraft game) {
        double now = ClientOrbitalState.orbitSeconds(0);
        var burns = ClientOrbitalState.maneuvers(ship.getUUID());
        var live = ClientOrbitalState.liveShip();
        if (live != null && !live.sample().ship().equals(ship.getUUID())) {
            live = null;
        }
        boolean firing = !ship.firingEngines().isEmpty();
        startedBurn |= node != null && execution != null && now >= ignition && firing;
        // A burn centered on its node still needs guidance after the map's prediction expires.
        boolean finishing = startedBurn && burns.contains(node) && (firing || now <= 2 * node.seconds() - ignition);
        var next = finishing ? node : burns.stream().filter(burn -> burn.seconds() >= now).findFirst().orElse(null);
        if (!Objects.equals(next, node)) {
            node = next;
            execution = null;
            plannedFrom = null;
            ignition = Double.NaN;
            remaining = Double.NaN;
            initialDeltaV = Double.NaN;
            startedBurn = false;
        }
        if (node != null && live != null) {
            if (ticks % 20 == 0 && !(game.screen instanceof OrbitalMapScreen || game.screen instanceof FuelTransferScreen)) {
                FuelTransferClient.requestReading(ship);
            }
            if (plannedFrom != live && (execution == null || !firing && !(now >= ignition))) {
                prepare(live, now);
                startedBurn |= execution != null && now >= ignition && firing;
            }
        }
        direction = execution == null || live == null ? null : toWorld(execution, now);
        if (direction != null) {
            var sample = live.sample();
            // Compare both velocities at the server sample's time, including during rapid warp.
            double measured = execution.remainingDeltaV(sample.seconds(), OrbitalMapOrbits.vector(sample.state().velocity()));
            if (firing && Double.isNaN(initialDeltaV)) {
                // The preceding sample still includes the velocity the first thrust tick has yet to deliver.
                initialDeltaV = Double.isNaN(remaining) ? measured : remaining;
            }
            remaining = measured;
        }
        sync(game);
        ticks++;
    }

    private void prepare(OrbitalMapShip live, double now) {
        plannedFrom = live;
        var orbit = live.orbit();
        execution = orbit == null ? null : OrbitalMapForecast.execution(
                new OrbitalMapOrbits(ClientOrbitalState.system(), orbit), node, now);
        if (execution != null) {
            var propulsion = OrbitalShipPropulsion.estimateLive(ship, fuel);
            var budget = propulsion == null ? null : ManeuverBudget.estimate(propulsion, List.of(node), node, now);
            ignition = budget == null || budget.seconds() <= 0 ? Double.NaN : budget.ignitionSeconds(node);
        }
    }

    @Nullable
    private Vec3 toWorld(Execution execution, double now) {
        var inertial = OrbitalMapOrbits.minecraftVector(execution.direction());
        var level = ship.level();
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            return OrbitalRegion.toLocal(inertial);
        }
        var system = ClientOrbitalState.system();
        var body = system.findBody(level.dimension().location());
        var position = SableShipCamera.handoffAnchor(ship, 1);
        if (body == null || position == null || !PlanetFrame.isInProjection(body, position)) {
            return null;
        }
        // The east, up and south directions depend on longitude and latitude.
        var frame = PlanetFrame.atDimension(system, body, 0, WorldWrapping.in(level).fold(position), now);
        return frame.toDimensionDirection(inertial).normalize();
    }

    private void sync(Minecraft game) {
        var connection = game.getConnection();
        if (connection == null || !ManeuverAttitude.available(connection)) {
            return;
        }
        if (sent != null && (deleted || direction == null)) {
            PacketDistributor.sendToServer(new ManeuverAttitude(ship.getId(), Optional.empty()));
            sent = null;
        }
        deleted = false;
        if (direction != null && (!node.equals(sent) || ticks - lastSent >= 20)) {
            PacketDistributor.sendToServer(new ManeuverAttitude(ship.getId(), Optional.of(direction)));
            lastSent = ticks;
            sent = node;
        }
    }

    @Nullable
    static Guidance guidance(AssembledShipEntity ship, float partialTick) {
        var guidance = active;
        if (guidance == null || guidance.ship != ship || guidance.direction == null) {
            return null;
        }
        double until = guidance.ignition - ClientOrbitalState.orbitSeconds(partialTick);
        String countdown = Double.isNaN(until) ? "—" : until > 0 ? "T−" + OrbitalMapScreen.duration(until)
                : "T+" + OrbitalMapScreen.duration(Math.floor(-until));
        // Before ignition, show the planned impulse. A propagated post-burn orbit can differ slightly even while coasting.
        double remaining = Double.isNaN(guidance.initialDeltaV) ? guidance.node.deltaV().length() : guidance.remaining;
        double fraction = guidance.initialDeltaV > 0 ? Math.clamp(guidance.remaining / guidance.initialDeltaV, 0, 1) : 1;
        return new Guidance(guidance.direction, remaining, fraction, countdown);
    }

    @Nullable
    static Component status(AssembledShipEntity ship, float partialTick) {
        var guidance = guidance(ship, partialTick);
        if (guidance == null) {
            return null;
        }
        var nose = SableShipCamera.pilotUp(ship, partialTick);
        if (nose == null) {
            return null;
        }
        var remaining = guidance.complete() ? Component.translatable(TEXT + "complete")
                : Component.translatable(TEXT + "delta_v", String.format(Locale.ROOT, "%.2f", guidance.remaining()));
        double angle = Math.toDegrees(Math.acos(Math.clamp(nose.dot(guidance.direction()), -1, 1)));
        return Component.translatable(TEXT + "status", guidance.countdown(), remaining, String.format(Locale.ROOT, "%.1f", angle));
    }

    record Guidance(Vec3 direction, double remaining, double fraction, String countdown) {
        boolean complete() {
            return remaining < 0.5;
        }
    }
}
