package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ManeuverGuidance;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.ManeuverStatus;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState.ManeuverPlan;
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
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Guidance for the current pilot's local plan, independent of whether the map is open. */
public final class ClientManeuver {
    private static final String TEXT = "flight.blockspaceprogram.maneuver.";
    private static final int REPORT_TICKS = 60;
    private static final int SEPARATION_TICKS = 20;
    @Nullable private static ClientManeuver active;
    @Nullable private static ClientManeuver previousSeat;
    @Nullable private static ManeuverStatus pendingStatus;
    private static int separationTicks;

    private AssembledShipEntity ship;
    @Nullable private Burn node;
    @Nullable private Execution execution;
    @Nullable private OrbitalMapShip plannedFrom;
    @Nullable private Vec3 direction;
    @Nullable private ManeuverStatus status;
    @Nullable private Report report;
    @Nullable private Burn sent;
    private double engineIgnition = Double.NaN;
    @Nullable private Vec3 residual;
    private boolean sentAutomatic;
    private boolean startedBurn;
    private boolean deleted;
    private int expiredAt = -1;
    private int ticks;
    private int lastSent;

    private ClientManeuver(AssembledShipEntity ship) {
        this.ship = ship;
    }

    static void tick(Minecraft game, @Nullable AssembledShipEntity ship) {
        if (!ModList.get().isLoaded("sable")) {
            return;
        }
        if (previousSeat != null && (previousSeat.ship.level() != game.level || --separationTicks == 0)) {
            previousSeat = null;
            pendingStatus = null;
        }
        if (active != null && active.ship != ship) {
            if (active.ship.level() == game.level && active.sent != null) {
                previousSeat = active;
                separationTicks = SEPARATION_TICKS;
            } else {
                pendingStatus = null;
            }
            active = null;
        }
        if (ship == null) {
            return;
        }
        if (active == null) {
            var previous = previousSeat;
            active = previous != null && previous.ship.getUUID().equals(ship.getUUID())
                    ? resumeOn(previous, ship) : new ClientManeuver(ship);
        }
        if (pendingStatus != null && pendingStatus.shipId() == ship.getId()) {
            var status = pendingStatus;
            pendingStatus = null;
            receiveStatus(status);
        }
        active.update(game);
    }

    private static ClientManeuver resumeOn(ClientManeuver previous, AssembledShipEntity ship) {
        previous.ship = ship;
        previous.sent = null;
        previous.plannedFrom = null;
        previousSeat = null;
        return previous;
    }

    static void nodeDeleted(UUID ship, Burn node) {
        if (active != null && active.ship.getUUID().equals(ship) && node.equals(active.sent)) {
            active.deleted = true;
        }
    }

    static void receiveFuel(FuelTransferNetworking.Snapshot snapshot) {
        if (active != null && active.ship.getId() == snapshot.shipId()) {
            active.plannedFrom = null;
        }
    }

    public static void receiveStatus(ManeuverStatus status) {
        var pilot = active;
        if (pilot == null || pilot.ship.getId() != status.shipId()) {
            if (previousSeat != null || pilot != null && pilot.sent != null) {
                pendingStatus = status;
            }
            return;
        }
        var previous = previousSeat;
        // The server only sends a node's phase to the pilot whose guidance it is still using.
        if (pilot.sent == null && previous != null && previous.sent != null
                && previous.sent.seconds() == status.nodeSeconds()
                && status.phase() != Phase.INTERRUPTED) {
            ClientOrbitalState.moveManeuverPlan(previous.ship.getUUID(), pilot.ship.getUUID());
            active = pilot = resumeOn(previous, pilot.ship);
        }
        var plan = ClientOrbitalState.maneuverPlan(pilot.ship.getUUID());
        var burn = plan.burns().stream().filter(node -> node.seconds() == status.nodeSeconds()).findFirst().orElse(null);
        if (burn == null) {
            return;
        }
        if (burn.equals(pilot.node)) {
            pilot.status = status;
        }
        Phase previousPhase = plan.phase(burn);
        plan.recordPhase(burn, status.phase());
        plan.recordExecution(burn, status.plan());
        if (ManeuverPlan.isOutcome(status.phase()) && status.phase() != previousPhase && plan.phase(burn) == status.phase()) {
            pilot.report = new Report(burn, status, pilot.ticks, plan.automatic(burn));
        }
    }

    private void update(Minecraft game) {
        double now = ClientOrbitalState.orbitSeconds(0);
        var plan = ClientOrbitalState.maneuverPlan(ship.getUUID());
        var burns = plan.burns();
        var live = ClientOrbitalState.liveShip();
        if (live != null && !live.sample().ship().equals(ship.getUUID())) {
            live = null;
        }
        boolean firing = !ship.firingEngines().isEmpty();
        boolean maneuverThrottle = ship.throttleMode() == ThrottleMode.MANEUVER;
        Phase phase = node == null ? Phase.NONE : plan.phase(node);
        boolean ended = ManeuverPlan.isOutcome(phase);
        startedBurn |= execution != null && (phase == Phase.BURNING || phase == Phase.TAPERING || phase == Phase.MANUAL_RCS
                || firing && (maneuverThrottle || now >= ignition() || ship.attitudeMode() == AttitudeMode.MANEUVER));
        if (node != null && node.seconds() < now && expiredAt < 0) {
            expiredAt = ticks;
        }
        // The lead time is estimated at full throttle. Paused or part-throttle burns can run past the node.
        boolean controlledBurn = (startedBurn || phase == Phase.NEEDS_RCS) && maneuverThrottle && !ended;
        boolean finishing = controlledBurn || startedBurn && !ended
                && (firing || now <= 2 * node.seconds() - ignition());
        boolean awaitingDeadline = node != null && plan.canIgniteAutomatically(node) && expiredAt >= 0 && ticks - expiredAt < 40;
        var next = node != null && burns.contains(node) && !plan.completed(node) && (finishing || awaitingDeadline)
                ? node : plan.nextBurn(now);
        if (!Objects.equals(next, node)) {
            node = next;
            execution = null;
            plannedFrom = null;
            engineIgnition = Double.NaN;
            residual = null;
            status = null;
            startedBurn = false;
            expiredAt = -1;
        }
        ManeuverThrottle.Guidance message = null;
        direction = null;
        if (node != null && live != null) {
            if (ticks % 20 == 0 && !(game.screen instanceof OrbitalMapScreen || game.screen instanceof FuelTransferScreen)) {
                FuelTransferClient.requestReading(ship);
            }
            if (plannedFrom != live && (execution == null || !startedBurn && !(now >= ignition() - 5))) {
                prepare(live, now);
            }
            var toWorld = execution == null ? null : worldAxes(ship, now);
            if (toWorld != null) {
                var sample = live.sample();
                var plannedDirection = toWorld.apply(OrbitalMapOrbits.minecraftVector(execution.direction())).normalize();
                // Compare both velocities at the server sample's time, including during rapid warp.
                double gravitationalParameter = execution.planned().center().equals(sample.center())
                        ? ClientOrbitalState.system().body(sample.center()).gravitationalParameter() : 0;
                var deltaV = toWorld.apply(OrbitalMapOrbits.minecraftVector(execution.remainingVelocity(sample.seconds(),
                        OrbitalMapOrbits.motion(sample.state()), gravitationalParameter)));
                direction = status != null && status.direction().lengthSqr() > 0 ? status.direction() : plannedDirection;
                residual = status != null ? status.residualVelocity() : startedBurn ? deltaV : plannedDirection.scale(node.deltaV().length());
                message = new ManeuverThrottle.Guidance(vector(plannedDirection),
                        vector(deltaV), sample.orbitTicks(), engineIgnition, node.seconds(), node.deltaV().length(),
                        plan.canIgniteAutomatically(node));
            }
        }
        boolean frequent = controlledBurn || now >= ignition() - 5 && !ended || maneuverThrottle && firing;
        sync(game, message, frequent);
        ticks++;
    }

    private void prepare(OrbitalMapShip live, double now) {
        plannedFrom = live;
        var orbit = live.orbit();
        execution = orbit == null ? null : OrbitalMapForecast.execution(
                new OrbitalMapOrbits(ClientOrbitalState.system(), orbit), node, now);
        if (execution != null) {
            var propulsion = OrbitalShipPropulsion.estimateLive(ship, FuelTransferClient.reading(ship));
            var budget = propulsion == null ? null : ManeuverBudget.estimate(propulsion, List.of(node), node, now);
            engineIgnition = budget == null || budget.seconds() <= 0 ? Double.NaN : budget.ignitionSeconds(node);
        }
    }

    private double ignition() {
        return status == null ? engineIgnition : status.ignitionSeconds();
    }

    @Nullable
    static UnaryOperator<Vec3> worldAxes(AssembledShipEntity ship, double now) {
        var level = ship.level();
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            return OrbitalRegion::toLocal;
        }
        var system = ClientOrbitalState.system();
        var body = system.bodyInDimension(level.dimension().location());
        var position = SableShipCamera.handoffAnchor(ship, 1);
        if (body == null || position == null || !PlanetFrame.isInProjection(body, position)) {
            return null;
        }
        // The east, up and south directions depend on longitude and latitude.
        var frame = PlanetFrame.atDimension(system, body, 0, WorldWrapping.in(level).fold(position), now);
        return frame::toDimensionDirection;
    }

    private static Vector3d vector(Vec3 direction) {
        return new Vector3d(direction.x, direction.y, direction.z);
    }

    private void sync(Minecraft game, @Nullable ManeuverThrottle.Guidance message, boolean frequent) {
        var connection = game.getConnection();
        if (connection == null || !ManeuverGuidance.available(connection)) {
            return;
        }
        // Only abandon the server's node when it leaves the plan or guidance moves on without a replacement.
        // Missing trajectory samples instead let the server's normal guidance timeout apply.
        if (sent != null && (deleted || node == null)) {
            PacketDistributor.sendToServer(new ManeuverGuidance(ship.getId(), Optional.empty()));
            sent = null;
        }
        deleted = false;
        if (message != null && (frequent || !node.equals(sent) || sentAutomatic != message.automatic() || ticks - lastSent >= 20)) {
            PacketDistributor.sendToServer(new ManeuverGuidance(ship.getId(), Optional.of(message)));
            lastSent = ticks;
            sent = node;
            sentAutomatic = message.automatic();
        }
    }

    @Nullable
    static Guidance guidance(AssembledShipEntity ship, float partialTick) {
        var guidance = active;
        if (guidance == null || guidance.ship != ship || guidance.direction == null || guidance.residual == null) {
            return null;
        }
        var plan = ClientOrbitalState.maneuverPlan(ship.getUUID());
        double now = ClientOrbitalState.orbitSeconds(partialTick);
        var phase = plan.displayPhase(guidance.node, now);
        if (phase == Phase.NONE && ship.throttleMode() == ThrottleMode.MANEUVER) {
            phase = Phase.READY;
        }
        double remaining = guidance.residual.length();
        double fraction = Math.clamp(remaining / guidance.node.deltaV().length(), 0, 1);
        double until = guidance.ignition() - now;
        String countdown = ManeuverPlan.isOutcome(phase) || Double.isNaN(until) ? "—"
                : until > 0 ? "T−" + OrbitalMapScreen.duration(until)
                : "T+" + OrbitalMapScreen.duration(Math.floor(-until));
        return new Guidance(guidance.direction, remaining, fraction, countdown, phase, plan.automatic(guidance.node));
    }

    static void addHudLines(List<Component> lines, AssembledShipEntity ship, float partialTick) {
        var reading = hudReading(ship, partialTick, SableShipCamera.pilotOrientation(ship, partialTick));
        if (reading == null) {
            return;
        }
        // The legacy overlay places each new line above the preceding one.
        if (reading.hint() != null) {
            lines.add(reading.hint());
        }
        var components = reading.components();
        if (components != null) {
            lines.add(components);
        }
        var phase = phaseText(reading.phase(), reading.automatic());
        var guidance = reading.guidance();
        if (ManeuverPlan.isOutcome(reading.phase())) {
            lines.add(reading.phase() == Phase.COMPLETE ? phase.append(" · ").append(remainingText(reading.remaining())) : phase);
        } else if (guidance != null) {
            double angle = reading.angle();
            var detail = Double.isFinite(angle)
                    ? Component.translatable(TEXT + "status", guidance.countdown(), remainingText(guidance.remaining()),
                            String.format(Locale.ROOT, "%.1f", angle))
                    : Component.translatable(TEXT + "bar", String.format(Locale.ROOT, "%.2f", guidance.remaining()), guidance.countdown());
            lines.add(reading.phase() == Phase.NONE ? detail : phase.append(" · ").append(detail));
        }
    }

    static @Nullable HudReading hudReading(AssembledShipEntity ship, float partialTick, @Nullable Quaterniondc orientation) {
        var report = recentReport(ship);
        if (report != null) {
            return new HudReading(null, report.status().phase(), report.status().residualVelocity(), orientation,
                    report.automatic(), false, null);
        }
        var guidance = guidance(ship, partialTick);
        if (guidance != null) {
            var execution = active.status == null ? ManeuverThrottle.Plan.MAIN_ENGINE : active.status.plan();
            var hint = guidance.phase() == Phase.NEEDS_RCS ? Component.translatable(TEXT + "needs_rcs",
                    String.format(Locale.ROOT, "%.2f", ManeuverThrottle.tolerance(active.node.deltaV().length()))) : null;
            return new HudReading(guidance, guidance.phase(), active.residual, orientation, guidance.automatic(),
                    execution.method() == ManeuverThrottle.Method.RCS, hint);
        }
        if (active != null && active.ship == ship && active.node != null) {
            var plan = ClientOrbitalState.maneuverPlan(ship.getUUID());
            var phase = plan.displayPhase(active.node, ClientOrbitalState.orbitSeconds(partialTick));
            if (ManeuverPlan.isOutcome(phase)) {
                return new HudReading(null, phase, active.residual, orientation, plan.automatic(active.node), false, null);
            }
        }
        return null;
    }

    private static @Nullable Report recentReport(AssembledShipEntity ship) {
        var pilot = active;
        if (pilot == null || pilot.ship != ship) {
            return null;
        }
        var report = pilot.report;
        if (report == null || pilot.ticks - report.tick() >= REPORT_TICKS) {
            return null;
        }
        var plan = ClientOrbitalState.maneuverPlan(ship.getUUID());
        if (pilot.startedBurn && pilot.node != null && !ManeuverPlan.isOutcome(plan.phase(pilot.node))) {
            return null;
        }
        return plan.phase(report.node()) == report.status().phase() ? report : null;
    }

    private static MutableComponent phaseText(Phase phase, boolean automatic) {
        var state = Component.translatable(phase == Phase.NEEDS_RCS
                ? "flight.blockspaceprogram.instruments.maneuver.needs_rcs" : TEXT + phase.id());
        return automatic ? Component.translatable(TEXT + "automatic").append(" · ").append(state) : state;
    }

    private static Component remainingText(double remaining) {
        return Component.translatable(TEXT + "delta_v", String.format(Locale.ROOT, "%.2f", remaining));
    }

    record Guidance(Vec3 direction, double remaining, double fraction, String countdown, Phase phase, boolean automatic) {}

    private record Report(Burn node, ManeuverStatus status, int tick, boolean automatic) {}

    record HudReading(@Nullable Guidance guidance, Phase phase, @Nullable Vec3 residual, @Nullable Quaterniondc orientation,
                      boolean automatic, boolean pureRcs, @Nullable Component hint) {
        double remaining() {
            return residual == null ? Double.NaN : residual.length();
        }

        double angle() {
            if (pureRcs || phase == Phase.NEEDS_RCS || guidance == null || orientation == null) {
                return Double.NaN;
            }
            var nose = orientation.transformPositiveY(new Vector3d());
            return Math.toDegrees(Math.acos(Math.clamp(nose.dot(vector(guidance.direction())), -1, 1)));
        }

        @Nullable Component components() {
            if (residual == null || orientation == null) {
                return null;
            }
            var local = orientation.transformInverse(vector(residual));
            return Component.translatable(TEXT + "components", signed(-local.z), signed(local.x), signed(local.y));
        }

        private static String signed(double value) {
            return String.format(Locale.ROOT, "%+.2f", Math.abs(value) < 0.005 ? 0 : value);
        }

        HudReading withOrientation(Quaterniondc orientation) {
            return new HudReading(guidance, phase, residual, orientation, automatic, pureRcs, hint);
        }
    }
}
