package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.Pose;
import io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.Reading;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.CaptureLimits;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.Port;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

import static io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.vec;
import static io.github.jxt159753.blockspaceprogram.assembly.DockingAssistPorts.vector;

public final class DockingAssistTrials {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Vec3 START = new Vec3(8, 128, 8);
    private static final double CAPTURE_SECONDS = 2;
    private static final double TRIAL_SECONDS = 3;
    private static final double VELOCITY_NOISE = 0.005;
    private static final List<Scenario> SCENARIOS = List.of(
            new Scenario("straight-control", 1, new Vec3(0.94, 0, 0), new Vec3(-0.9, 0, 0), 0, 0, false, false),
            new Scenario("straight-1-to-1", 1, new Vec3(0.94, 0, 0), new Vec3(-0.9, 0, 0), 0, 0, true, true),
            new Scenario("offset-1-to-1", 1, new Vec3(0.85, 0.24, 0.26), new Vec3(-0.88, 0, 0), 13, 0.08, true, true),
            new Scenario("offset-1-to-20", 20, new Vec3(0.85, 0.24, 0.26), new Vec3(-0.88, 0, 0), 13, 0.08, true, true),
            new Scenario("edge-1-to-20", 20, new Vec3(0.90, -0.25, -0.31), new Vec3(-0.90, 0.12, 0.18), 14.5, -0.13, true, true),
            new Scenario("outside-speed", 1, new Vec3(0.85, 0, 0), new Vec3(-1.1, 0, 0), 0, 0, true, false));

    private final ServerLevel level;
    private final PrintWriter trace;
    private int next;
    private int warmup;
    private int cleanup;
    private int failures;
    private AssembledShipEntity station;
    private AssembledShipEntity visitor;
    private Trial current;

    private DockingAssistTrials(ServerLevel level) throws IOException {
        this.level = level;
        trace = new PrintWriter(Files.newBufferedWriter(Path.of("docking-assist.csv")));
        trace.println("scenario,seconds,soft,hard,axial_m,lateral_u_m,lateral_v_m,closing_m_s,distance_m,"
                + "port_speed_m_s,angle_degrees,relative_velocity_residual_m_s,rebound");
    }

    static void start(MinecraftServer server) {
        try {
            NeoForge.EVENT_BUS.register(new DockingAssistTrials(Objects.requireNonNull(server.getLevel(BlockSpaceProgram.ORBITAL_SPACE))));
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot write docking assist trace", error);
        }
    }

    @SubscribeEvent
    public void advance(ServerTickEvent.Post event) {
        if (cleanup > 0) {
            if (--cleanup == 0) {
                LOGGER.info("DOCKING_ASSIST DONE failures={}", failures);
                event.getServer().halt(false);
            }
            return;
        }
        if (current != null) {
            if (!visitor.isRemoved() && !station.isRemoved() && current.seconds < TRIAL_SECONDS) {
                return;
            }
            boolean merged = station.design().links().stream().anyMatch(ShipDesign.Link::docking)
                    || visitor.design().links().stream().anyMatch(ShipDesign.Link::docking);
            if (!current.report(merged)) {
                failures++;
            }
            trace.flush();
            discardShips();
            current = null;
        }
        if (next < SCENARIOS.size()) {
            var scenario = SCENARIOS.get(next);
            if (station == null) {
                station = DockingAssistTestShips.spawn(level, START, 1, scenario.massRatio);
                visitor = DockingAssistTestShips.spawn(level, START.add(5, 0, 0), 1, 1);
                // Allow the native bodies to receive mass and inertia before the first impulse.
                for (var ship : List.of(station, visitor)) {
                    var flight = Objects.requireNonNull(ship.activeFlight());
                    flight.setMotion(flight.motion());
                }
                warmup = 4;
            } else if (--warmup == 0) {
                startTrial(scenario);
                next++;
            }
            return;
        }
        testSelection();
        discardShips();
        // Let Sable process removal before the final world save.
        cleanup = 3;
    }

    @SubscribeEvent
    public void prePhysics(ForgeSablePrePhysicsTickEvent event) {
        if (current != null && event.getPhysicsSystem().getLevel() == level) {
            current.pre(event.getPhysicsSystem(), event.getTimeStep());
        }
    }

    @SubscribeEvent
    public void postPhysics(ForgeSablePostPhysicsTickEvent event) {
        if (current != null && event.getPhysicsSystem().getLevel() == level) {
            current.post(event.getPhysicsSystem(), event.getTimeStep());
        }
    }

    @SubscribeEvent
    public void close(ServerStoppingEvent event) {
        discardShips();
        trace.close();
        NeoForge.EVENT_BUS.unregister(this);
    }

    private void startTrial(Scenario scenario) {
        var first = body(station, DockingAssistTestShips.ports(station).getFirst());
        var second = body(visitor, DockingAssistTestShips.ports(visitor).getFirst());
        var alignment = PartPose.align(second.port.normal(), second.port.tangent(),
                first.port.normal().getOpposite(), first.port.tangent());
        var rotation = new Quaterniond(PartPose.orientation(alignment)).normalize()
                .rotateLocalZ(Math.toRadians(scenario.angle));
        DockingAssistTestShips.positionPort(level, station, first.port, START, new Quaterniond(), Vec3.ZERO, Vec3.ZERO);
        DockingAssistTestShips.positionPort(level, visitor, second.port, START.add(scenario.offset), rotation,
                scenario.velocity, new Vec3(0, 0, scenario.spin));
        current = new Trial(scenario, first, second);
    }

    private void testSelection() {
        station = DockingAssistTestShips.spawn(level, START, 5, 1);
        visitor = DockingAssistTestShips.spawn(level, START.add(40, 0, 0), 1, 1);
        var targetPorts = DockingAssistTestShips.ports(station);
        var first = body(station, targetPorts.getFirst());
        var other = body(visitor, DockingAssistTestShips.ports(visitor).getFirst());
        var alignment = PartPose.align(other.port.normal(), other.port.tangent(), first.port.normal().getOpposite(),
                first.port.tangent());
        var rotation = new Quaterniond(PartPose.orientation(alignment)).normalize();
        var physics = SubLevelPhysicsSystem.require(level);
        DockingAssistTestShips.positionPort(level, station, first.port, START, new Quaterniond(), Vec3.ZERO, Vec3.ZERO);
        var targets = targetPorts.stream().map(port -> body(station, port).sample(physics).pose).toList();
        for (int expected : List.of(1, 3)) {
            var start = START.add(35, 0, 4);
            var aim = targets.get(expected).point().subtract(start).normalize().scale(5);
            DockingAssistTestShips.positionPort(level, visitor, other.port, start, rotation, aim, Vec3.ZERO);
            var pair = DockingAssistPorts.approach(targets, List.of(other.sample(physics).pose));
            int chosen = pair == null ? -1 : pair.first().port().key().marker();
            LOGGER.info("DOCKING_ASSIST SELECTION ports={} nearest=2 aimed={} chosen={}", targets.size(), expected, chosen);
            if (chosen != expected) {
                failures++;
            }
        }
    }

    private void discardShips() {
        if (station != null) {
            remove(station);
            station = null;
        }
        if (visitor != null) {
            remove(visitor);
            visitor = null;
        }
    }

    private static void remove(AssembledShipEntity ship) {
        var flight = ship.activeFlight();
        if (flight != null) {
            flight.removeForOrbit();
        }
    }

    private Body body(AssembledShipEntity ship, Port port) {
        var flight = Objects.requireNonNull(ship.activeFlight());
        return new Body(DockingAssistTestShips.subLevel(level, flight), port, flight.plotPosition());
    }

    private record Scenario(String name, int massRatio, Vec3 offset, Vec3 velocity, double angle, double spin,
                            boolean enableAssist, boolean expectAssist) {}

    private record Body(ServerSubLevel subLevel, Port port, Vec3 origin) {
        Sample sample(SubLevelPhysicsSystem physics) {
            var pose = subLevel.logicalPose();
            var point = vec(pose.transformPosition(vector(port.center().add(origin))));
            var pipeline = physics.getPipeline();
            var linear = vec(pipeline.getLinearVelocity(subLevel, new Vector3d()));
            var spin = vec(pipeline.getAngularVelocity(subLevel, new Vector3d()));
            var velocity = linear.add(spin.cross(point.subtract(vec(pose.position()))));
            var mass = subLevel.getMassTracker();
            return new Sample(new Pose(port, point, velocity, new Quaterniond(pose.orientation())), linear,
                    new SoftCaptureDynamics.Body(new Vector3d(pose.position()), vector(point), vector(velocity),
                            new Quaterniond(pose.orientation()), vector(spin), mass.getInverseMass(), mass.getInverseInertiaTensor()));
        }

        void apply(SubLevelPhysicsSystem physics, Pose pose, SoftCaptureDynamics.Impulse impulse) {
            physics.getPipeline().applyLinearAndAngularImpulse(subLevel, pose.rotation().transformInverse(impulse.linear()),
                    pose.rotation().transformInverse(impulse.angular()), true);
        }
    }

    private record Sample(Pose pose, Vec3 linear, SoftCaptureDynamics.Body dynamics) {}

    private final class Trial {
        private final Scenario scenario;
        private final Body first;
        private final Body second;
        private final CaptureLimits hardLimits = CaptureLimits.of(ShipServerConfig.DOCK_DISTANCE.get(),
                ShipServerConfig.DOCK_SPEED.get(), ShipServerConfig.DOCK_ANGLE.get());
        private PartPose alignment;
        private double seconds;
        private double start = Double.NaN;
        private double withinHardLimits = Double.NaN;
        private double maxCrossing;
        private double maxResidual;
        private double previousClosing;
        private int approachReversals;
        private int rebounds;
        private Vec3 expectedRelative;
        private boolean applying;

        Trial(Scenario scenario, Body first, Body second) {
            this.scenario = scenario;
            this.first = first;
            this.second = second;
            LOGGER.info("DOCKING_ASSIST START {} visitor_kg={} station_kg={}", scenario.name,
                    second.subLevel.getMassTracker().getMass(), first.subLevel.getMassTracker().getMass());
        }

        void pre(SubLevelPhysicsSystem physics, double step) {
            var a = first.sample(physics);
            var b = second.sample(physics);
            applying = false;
            expectedRelative = b.linear.subtract(a.linear);
            if (alignment == null) {
                alignment = a.pose.alignment(b.pose, CaptureLimits.of(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 45));
            }
            if (scenario.enableAssist && Double.isNaN(start)) {
                var candidate = a.pose.alignment(b.pose, DockingAssistPorts.SOFT_LIMITS);
                if (candidate != null) {
                    var layout = ShipDocking.merge(station.design(), visitor.design(), candidate, first.port, second.port);
                    if (layout != null && layout.isValidLayout()) {
                        start = seconds;
                        alignment = candidate;
                    }
                }
            }
            if (!Double.isNaN(start) && seconds - start < CAPTURE_SECONDS) {
                var rotation = new Quaterniond(PartPose.orientation(alignment.rotation())).normalize();
                var pull = SoftCaptureDynamics.pull(a.dynamics, b.dynamics, rotation, step);
                expectedRelative = expectedRelative.add(vec(pull.second().linear()).scale(b.dynamics.inverseMass()))
                        .subtract(vec(pull.first().linear()).scale(a.dynamics.inverseMass()));
                first.apply(physics, a.pose, pull.first());
                second.apply(physics, b.pose, pull.second());
                applying = true;
            }
        }

        void post(SubLevelPhysicsSystem physics, double step) {
            seconds += step;
            var a = first.sample(physics);
            var b = second.sample(physics);
            var reading = Reading.from(a.pose, b.pose, Objects.requireNonNull(alignment));
            boolean hard = a.pose.alignment(b.pose, hardLimits) != null;
            if (hard && Double.isNaN(withinHardLimits)) {
                withinHardLimits = seconds;
            }
            double residual = b.linear.subtract(a.linear).distanceTo(expectedRelative);
            maxResidual = Math.max(maxResidual, residual);
            maxCrossing = Math.max(maxCrossing, -reading.axial());
            boolean reversed = previousClosing > VELOCITY_NOISE && reading.closing() < -VELOCITY_NOISE;
            boolean rebound = reversed && residual > VELOCITY_NOISE;
            if (reversed) {
                approachReversals++;
            }
            if (rebound) {
                rebounds++;
            }
            if (Math.abs(reading.closing()) > VELOCITY_NOISE) {
                previousClosing = reading.closing();
            }
            trace.printf(Locale.ROOT, "%s,%.6f,%s,%s,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%s%n",
                    scenario.name, seconds, applying, hard, reading.axial(), reading.lateralU(), reading.lateralV(),
                    reading.closing(), reading.distance(), reading.speed(), reading.angleDegrees(), residual, rebound);
        }

        boolean report(boolean merged) {
            LOGGER.info("DOCKING_ASSIST RESULT {} start_s={} hard_s={} merged={} end_s={} crossing_m={} "
                            + "max_residual_m_s={} reversals={} rebounds={}",
                    scenario.name, rounded(start), rounded(withinHardLimits), merged, rounded(seconds), rounded(maxCrossing),
                    rounded(maxResidual), approachReversals, rebounds);
            return scenario.expectAssist ? merged && seconds - start <= CAPTURE_SECONDS : Double.isNaN(start);
        }

        private static String rounded(double value) {
            return String.format(Locale.ROOT, "%.6f", value);
        }
    }
}
