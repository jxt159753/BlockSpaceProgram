package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent.Stage;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Server-side adapter. The controller, its target and its audience live only for this separation. */
final class ShipRecovery {
    private final ServerLevel level;
    private final AssembledShipEntity ship;
    private final int command;
    private final Vec3 target;
    private final BoosterRecovery program;
    @Nullable private final UUID pilot;
    private final Quaterniond upright;
    private final double clearance;
    private final double descentArea;
    private final long start;
    private double drift;
    private long predictionTick = Long.MIN_VALUE;
    private boolean legs;
    private boolean applying;

    static @Nullable Vec3 target(AssembledShipEntity ship, RecoveryPlan.Target mode,
            @Nullable LandingReport prediction, @Nullable ServerPlayer pilot) {
        var level = (ServerLevel) ship.level();
        var wrapping = WorldWrapping.in(level);
        var sites = LandingSites.get(level);
        if (mode == RecoveryPlan.Target.HOME) {
            var pad = ship.launchPad();
            if (pad == null) {
                warn(pilot, "no_pad");
                return null;
            }
            var center = Vec3.atBottomCenterOf(pad.above());
            var marker = sites.nearestMarker(center, 1_000, wrapping);
            return marker == null ? center : marker;
        }
        var marker = prediction == null ? null
                : sites.nearestMarker(prediction.impact(), ShipServerConfig.TARGET_RADIUS.get(), wrapping);
        if (marker == null) warn(pilot, "no_marker");
        return marker;
    }

    static void warn(@Nullable ServerPlayer player, String reason) {
        if (player != null) player.displayClientMessage(Component.translatable("flight.blockspaceprogram.recovery." + reason), true);
    }

    ShipRecovery(AssembledShipEntity ship, int command, Vec3 target, @Nullable ServerPlayer pilot,
            Quaterniondc orientation, Vector3dc thrust, Vector3dc center, double descentArea, BoosterRecovery.Tuning tuning) {
        this.ship = ship;
        this.level = (ServerLevel) ship.level();
        this.command = command;
        this.target = target;
        this.pilot = pilot == null ? null : pilot.getUUID();
        var plan = ship.design().nodes().get(command).recovery();
        this.program = new BoosterRecovery(tuning, plan.reserveKg());
        this.start = level.getGameTime();
        this.descentArea = descentArea;
        var axis = thrust.normalize(new Vector3d());
        var forward = orientation.transform(axis, new Vector3d());
        upright = new Quaterniond().rotationTo(forward, new Vector3d(0, 1, 0)).mul(orientation);
        double lowest = 0;
        for (var leg : ShipLandingLeg.mounts(ship.design())) {
            var anchor = leg.anchor();
            var foot = leg.deployment(1).foot(new Vector3d(anchor.x, anchor.y, anchor.z));
            lowest = Math.min(lowest, axis.dot(foot.sub(center)));
        }
        clearance = -lowest;
    }

    // Once coasting or descending, predict using the commanded tail-first attitude.
    // A broadside instant during the flip would otherwise shorten the estimated range.
    double predictionArea(double verticalSpeed, double current) {
        return verticalSpeed < 0 || program.phase() == Phase.COAST ? descentArea : current;
    }

    String phase() {
        return program.phase().name().toLowerCase(Locale.ROOT);
    }

    boolean applying() {
        return applying;
    }

    void report(Phase phase) {
        Stage stage = switch (phase) {
            case SEPARATE -> Stage.RECOVERY_SEPARATE;
            case RETURN -> Stage.RECOVERY_RETURN;
            case COAST -> Stage.RECOVERY_COAST;
            case ENTRY -> Stage.RECOVERY_ENTRY;
            case LAND -> Stage.RECOVERY_LAND;
            case SETTLE -> Stage.RECOVERY_SETTLE;
            case LANDED -> Stage.RECOVERY_LANDED;
            case ABORTED -> Stage.RECOVERY_ABORTED;
        };
        if (pilot != null || ship.owner() != null) {
            var caption = phase == Phase.LANDED ? stage.caption(String.format(Locale.ROOT, "%.1f",
                    WorldWrapping.in(level).delta(ship.dimensionCenter(), target).horizontalDistance())) : stage.caption();
            send(pilot, stage, caption);
            if (!Objects.equals(pilot, ship.owner())) send(ship.owner(), stage, caption);
        }
        ShipMilestoneEvent.post(stage, ship.getUUID(), ship.owner(), level.dimension().location());
    }

    private void send(@Nullable UUID id, Stage stage, Component caption) {
        var player = id == null ? null : level.getServer().getPlayerList().getPlayer(id);
        if (player != null) AssemblyNetworking.sendFlightCaption(player, stage.id(), caption);
    }

    void updatePrediction(@Nullable LandingReport report, Vec3 position, Vec3 velocity) {
        ship.setLandingReport(report);
        if (report == null) {
            predictionTick = Long.MIN_VALUE;
            return;
        }
        // Horizontal ballistic travel is parallel to velocity. Its effective duration
        // lets us account for thrust between the ten-tick prediction samples.
        predictionTick = report.gameTime();
        var travel = WorldWrapping.in(level).delta(position, report.impact());
        double speed = velocity.horizontalDistanceSqr();
        drift = speed < 1e-6 ? report.seconds() : Math.clamp(
                (travel.x * velocity.x + travel.z * velocity.z) / speed, 0, report.seconds());
    }

    Phase tick(ShipFlightControl control, ShipFlightState state, Vec3 position, Vec3 velocity,
            Quaterniondc orientation, Vector3d thrust, double mass, boolean touching, boolean settled) {
        var profile = PlanetFlightProperties.profile(level.dimension().location());
        if (profile == null || state.isDamaged(command)
                || !state.landingLegs().hasWorkingLegs(state.damagedParts()) || thrust.lengthSquared() == 0) {
            return Phase.ABORTED;
        }
        var planet = profile.flight();
        long tick = level.getGameTime();
        var wrapping = WorldWrapping.in(level);
        var offset = wrapping.delta(position, target);
        double seconds = predictionTick == Long.MIN_VALUE ? 0 : Math.max(0, drift - (tick - predictionTick) * 0.05);
        double terrain = LandingReport.ground(level, wrapping, position.x, position.z);
        double height = position.y - (Double.isFinite(terrain) ? terrain : target.y) - clearance;
        double acceleration = thrust.length() / mass;
        var axis = orientation.transform(thrust.normalize());
        var previous = program.phase();
        var order = program.step(new BoosterRecovery.Observation((tick - start) * 0.05, height, offset.x, offset.z,
                velocity.x, velocity.y, velocity.z, offset.x - seconds * velocity.x, offset.z - seconds * velocity.z,
                seconds, axis, planet.gravityAt(position.y),
                0.5 * planet.seaLevelDensity() * planet.relativeDensityAt(position.y) * velocity.lengthSqr(),
                acceleration, state.fuelTransfer().fuelForNode(command), touching, settled, predictionTick == Long.MIN_VALUE));
        if (order.phase() == Phase.ABORTED || order.phase() == Phase.LANDED) return order.phase();
        applying = true;
        try {
            var desired = new Quaterniond().rotationTo(new Vector3d(0, 1, 0), order.direction()).mul(upright);
            control.holdShipOrientation(desired);
            control.setThrottle(ShipFlightControl.ThrottleMode.DIRECT, order.throttle());
            if (!legs && order.legs()) legs = control.setLandingLegs(true);
        } finally {
            applying = false;
        }
        if (order.phase() != previous) report(order.phase());
        return order.phase();
    }
}
