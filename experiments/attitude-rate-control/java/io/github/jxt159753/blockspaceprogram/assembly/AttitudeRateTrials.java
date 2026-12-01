package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Authority;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.InputMode;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Settings;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class AttitudeRateTrials {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean VERIFY = Boolean.getBoolean("bsp.attitudeRateControl.verify");
    private static final double MAX_Q_FRACTION = 0.99;
    private static final int POST_RELEASE_TICKS = 200;
    private static Run run;
    private static int warmup;
    private static boolean finished;

    private AttitudeRateTrials() {}

    static Settings settings(SableShipFlight flight) {
        return run != null && run.flight == flight ? run.scenario.settings : candidate(true);
    }

    private static Settings candidate(boolean rcs) {
        return new Settings(InputMode.RATE, Math.toRadians(ShipServerConfig.ATTITUDE_STOP_DEGREES.get()),
                Math.toRadians(ShipServerConfig.ATTITUDE_RATE_CAP.get()), rcs);
    }

    static int keys(SableShipFlight flight, int pilotKeys) {
        if (run == null || run.flight != flight || run.releaseTick >= 0) {
            return pilotKeys;
        }
        return switch (run.scenario.maneuver) {
            case RECOVER, ASCENT -> pilotKeys;
            case DUAL -> ShipFlightInput.PITCH_DOWN | ShipFlightInput.YAW_LEFT;
            case RELEASE_45, TURN_90 -> ShipFlightInput.PITCH_DOWN;
        };
    }

    static void observe(SableShipFlight flight, Authority authority, AttitudeRcsAuthority rcs, double pressure) {
        if (run != null && run.flight == flight && !run.sampled) {
            run.alpha = authority.axis(0, -1);
            run.jets = authority.jets().negative().x();
            run.rcsNanos = rcs == null ? 0 : rcs.nanos;
            run.rcsRebuilt = rcs != null && rcs.rebuilt;
            if (run.rcsRebuilt) {
                LOGGER.info("ATTITUDE RCS pure torque Nm positive={} negative={}",
                        authority.jets().positive(), authority.jets().negative());
            }
            run.pressure = pressure;
            run.sampled = true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!VERIFY || finished || !server.isDedicatedServer() || !server.isReady() || ++warmup < 40) {
            return;
        }
        try {
            if (!ModList.get().isLoaded("sable")) {
                var ship = AssembledShipEntity.spawnBenchmark(server.overworld(), AttitudeTrialShips.SMALL.design(false),
                        new Vec3(8.5, 90, 8.5));
                if (ship == null || ship.flightControl() != null) {
                    throw new IllegalStateException("Expected a static ship without Sable");
                }
                ship.discard();
                finish(server, "ATTITUDE PASS static ship without Sable");
                return;
            }
            if (run == null) {
                run = new Run(server);
                server.tickRateManager().requestGameToSprint(30_000);
            }
            if (run.tick()) {
                finish(server, "ATTITUDE DONE dedicated-server measurements");
            }
        } catch (RuntimeException | IOException error) {
            LOGGER.error("ATTITUDE FAIL", error);
            finish(server, "ATTITUDE STOP failed fixture");
        }
    }

    private static void finish(MinecraftServer server, String result) {
        if (run != null) {
            run.close();
            run = null;
        }
        LOGGER.info(result);
        finished = true;
        server.halt(false);
    }

    private enum Maneuver { RECOVER, RELEASE_45, TURN_90, DUAL, ASCENT }

    private record Scenario(AttitudeTrialShips ship, String mode, Maneuver maneuver, Settings settings) {}

    private static List<Scenario> scenarios() {
        var scenarios = new ArrayList<Scenario>();
        var legacy = new Settings(InputMode.LEGACY, 0, 0, false);
        var acceleration = new Settings(InputMode.ACCELERATION, 0, 0, false);
        var five = new Settings(InputMode.RATE, Math.toRadians(5), Math.toRadians(90), false);
        var ten = new Settings(InputMode.RATE, Math.toRadians(10), Math.toRadians(90), false);
        for (var ship : List.of(AttitudeTrialShips.SMALL, AttitudeTrialShips.MEDIUM, AttitudeTrialShips.LARGE)) {
            scenarios.add(new Scenario(ship, "legacy", Maneuver.RECOVER, legacy));
            scenarios.add(new Scenario(ship, "adaptive", Maneuver.RECOVER, acceleration));
            for (var maneuver : List.of(Maneuver.RELEASE_45, Maneuver.TURN_90)) {
                scenarios.add(new Scenario(ship, "A", maneuver, acceleration));
                scenarios.add(new Scenario(ship, "B5", maneuver, five));
                scenarios.add(new Scenario(ship, "B10", maneuver, ten));
            }
            scenarios.add(new Scenario(ship, "B5", Maneuver.DUAL, five));
            scenarios.add(new Scenario(ship, "B10", Maneuver.DUAL, ten));
            scenarios.add(new Scenario(ship, "candidate", Maneuver.TURN_90, candidate(false)));
        }
        for (var maneuver : List.of(Maneuver.RELEASE_45, Maneuver.TURN_90)) {
            scenarios.add(new Scenario(AttitudeTrialShips.RCS, "wheels", maneuver, candidate(false)));
            scenarios.add(new Scenario(AttitudeTrialShips.RCS, "wheels+jets", maneuver, candidate(true)));
        }
        scenarios.add(new Scenario(AttitudeTrialShips.SMALL, "candidate", Maneuver.ASCENT, candidate(false)));
        scenarios.add(new Scenario(AttitudeTrialShips.LARGE, "candidate", Maneuver.ASCENT, candidate(false)));
        return scenarios;
    }

    private static final class Run {
        private final MinecraftServer server;
        private final List<Scenario> scenarios = scenarios();
        private final PrintWriter trace;
        private final Vector3d travel = new Vector3d();
        private final Quaterniond previous = new Quaterniond();
        private final Quaterniond releasePose = new Quaterniond();
        private int next;
        private Scenario scenario;
        private AssembledShipEntity ship;
        private SableShipFlight flight;
        private int tick;
        private int releaseTick;
        private double peakPressure;
        private double mass;
        private boolean sampled;
        private double alpha;
        private double jets;
        private double pressure;
        private long rcsNanos;
        private boolean rcsRebuilt;

        Run(MinecraftServer server) throws IOException {
            this.server = server;
            trace = new PrintWriter(Files.newBufferedWriter(Path.of("attitude-rate-control.csv")));
            trace.println("ship,mode,maneuver,tick,release_tick,mass,pitch,yaw,roll,release_angle,rate,pitch_rate,"
                    + "alpha,rcs_brake_torque,pressure,altitude,vertical_speed,rcs_nanos,rcs_rebuilt");
            LOGGER.info("ATTITUDE START wheelTorque={} aeroTorque={}", ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get(),
                    ShipServerConfig.AERO_TORQUE_MULTIPLIER.get());
        }

        boolean tick() {
            if (flight == null) {
                if (next == scenarios.size()) {
                    return true;
                }
                start(scenarios.get(next++));
                return false;
            }
            if (!sampled || flight != ship.activeFlight()) {
                throw new IllegalStateException("Missing Sable physics step for " + scenario);
            }
            sample();
            sampled = false;
            if (finishedScenario()) {
                LOGGER.info("ATTITUDE RECORDED {} {} {} mass={} ticks={}", scenario.ship, scenario.mode,
                        scenario.maneuver, mass, tick);
                ship.discard();
                flight = null;
            }
            return false;
        }

        private void start(Scenario scenario) {
            this.scenario = scenario;
            boolean ascent = scenario.maneuver == Maneuver.ASCENT;
            var level = ascent ? server.overworld() : Objects.requireNonNull(server.getLevel(BlockSpaceProgram.ORBITAL_SPACE));
            var origin = new Vec3(8.5, 90, 8.5);
            level.getChunkAt(BlockPos.containing(origin));
            var design = scenario.ship.design(ascent);
            ship = Objects.requireNonNull(AssembledShipEntity.spawnBenchmark(level, design, origin));
            flight = Objects.requireNonNull(ship.activeFlight());
            mass = design.fullMass();
            tick = 0;
            releaseTick = -1;
            peakPressure = 0;
            sampled = false;
            travel.zero();
            previous.identity();
            if (scenario.maneuver == Maneuver.RECOVER) {
                previous.set(ShipFlightControls.heading(90, 0, 0));
                travel.x = Math.PI / 2;
            }
            flight.setMotion(new Motion(flight.motion().center(), Vec3.ZERO, previous, Vec3.ZERO));
            flight.setRcs(scenario.ship == AttitudeTrialShips.RCS);
            if (ascent) {
                flight.setThrottle(ThrottleMode.DIRECT, scenario.ship == AttitudeTrialShips.SMALL ? 0.32 : 1);
            } else {
                flight.holdAttitude(0, 0, 0);
            }
        }

        private void sample() {
            tick++;
            var motion = flight.motion();
            var pose = motion.orientation();
            travel.add(AttitudeRateController.rotationError(previous, pose));
            previous.set(pose);
            var localRate = pose.transformInverse(new Vector3d(motion.angularVelocity().x, motion.angularVelocity().y,
                    motion.angularVelocity().z));
            if (releaseTick < 0) {
                switch (scenario.maneuver) {
                    case RECOVER -> {}
                    case RELEASE_45, DUAL -> {
                        if (travel.x >= Math.PI / 4) {
                            release(pose);
                        }
                    }
                    case TURN_90 -> {
                        double brakingAngle = localRate.x * localRate.x / (2 * alpha);
                        if (travel.x + brakingAngle >= Math.PI / 2) {
                            release(pose);
                        }
                    }
                    case ASCENT -> {
                        peakPressure = Math.max(peakPressure, pressure);
                        if (peakPressure > 500 && pressure <= MAX_Q_FRACTION * peakPressure && motion.velocity().y > 0) {
                            flight.setAttitudeMode(AttitudeMode.HOLD);
                            release(pose);
                            previous.rotateX(Math.toRadians(2));
                            flight.setMotion(new Motion(motion.center(), motion.velocity(), previous, motion.angularVelocity()));
                            travel.set(Math.toRadians(2), 0, 0);
                        }
                    }
                }
            }
            double releaseAngle = releaseTick < 0 ? 0 : AttitudeRateController.rotationError(releasePose, previous).length();
            trace.printf(Locale.ROOT, "%s,%s,%s,%d,%d,%.1f,%.6f,%.6f,%.6f,%.6f,%.7f,%.7f,%.8f,%.3f,%.3f,%.3f,%.3f,%d,%b%n",
                    scenario.ship, scenario.mode, scenario.maneuver, tick, releaseTick, mass, Math.toDegrees(travel.x),
                    Math.toDegrees(travel.y), Math.toDegrees(travel.z), Math.toDegrees(releaseAngle),
                    localRate.length(), localRate.x, alpha, jets, pressure, motion.center().y, motion.velocity().y,
                    rcsNanos, rcsRebuilt);
        }

        private void release(Quaterniond pose) {
            releaseTick = tick;
            releasePose.set(pose);
        }

        private boolean finishedScenario() {
            if (scenario.maneuver == Maneuver.RECOVER) {
                return tick >= (scenario.settings.inputMode() == InputMode.LEGACY ? 1_600 : 700);
            }
            if (releaseTick < 0 && tick >= 1_600) {
                throw new IllegalStateException("Fixture never reached the release point " + scenario
                        + " pitch=" + Math.toDegrees(travel.x) + " maxPressure=" + peakPressure);
            }
            int wait = scenario.maneuver == Maneuver.ASCENT ? 400 : POST_RELEASE_TICKS;
            return releaseTick >= 0 && tick - releaseTick >= wait;
        }

        void close() {
            if (ship != null && !ship.isRemoved()) {
                ship.discard();
            }
            trace.close();
        }
    }
}
