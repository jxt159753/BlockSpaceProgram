package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Observation;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Stage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaterniond;
import org.slf4j.Logger;

/** Operator-only Sable trials in a disposable flat world. Start with an already separated, unmanned stage. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class BoosterRecoveryServer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_ACTIVE = 4;
    private static final List<Run> ACTIVE = new ArrayList<>();

    private BoosterRecoveryServer() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var command = Commands.literal("bsp_recovery_trial").requires(source -> source.hasPermission(2));
        for (var mode : List.of("home", "downrange", "fork")) {
            command.then(Commands.literal(mode)
                    .then(Commands.argument("sequence", IntegerArgumentType.integer(0, 9))
                            .executes(context -> start(context.getSource().getServer().overworld(), mode,
                                    IntegerArgumentType.getInteger(context, "sequence")))));
        }
        command.then(Commands.literal("status").executes(context -> {
            int loaded = 0;
            for (var entity : context.getSource().getServer().overworld().getAllEntities()) {
                if (entity instanceof AssembledShipEntity ship && ship.getTags().contains("bsp_recovery_trial")) {
                    ++loaded;
                    var flight = ship.activeFlight();
                    LOGGER.info("RECOVERY SHIP id={} state={}", ship.getUUID(), flight == null ? null : flight.telemetry());
                }
            }
            LOGGER.info("RECOVERY STATUS active={} loaded={}", ACTIVE.size(), loaded);
            return loaded;
        }));
        event.getDispatcher().register(command);
    }

    private static int start(ServerLevel level, String mode, int index) {
        if (!ModList.get().isLoaded("sable") || ACTIVE.size() >= MAX_ACTIVE
                || ACTIVE.stream().anyMatch(run -> run.index == index)) return 0;
        var stage = new Stage(mode.equals("fork"));
        double vx = 100 + 4 * index;
        double vy = Math.sqrt(250 * 250 - vx * vx);
        double x = 400 + 10 * index, z = 320 + 32 * index;
        var profile = PlanetFlightProperties.profile(level.dimension().location());
        if (profile == null) return 0;
        double y = profile.flight().seaLevel() + 2000;
        var separation = LandingReport.sample(level, profile, new Vec3(x, y, z), new Vec3(vx, vy, 0),
                stage.area(0, -1, 0) / stage.mass(BoosterRecovery.RESERVE));
        if (separation == null) return 0;
        double target = mode.equals("downrange") ? Math.rint(separation.impact().x / 50) * 50 : 0;
        double height = LandingReport.ground(level, WorldWrapping.in(level), target, z);
        int ground = (int) (Double.isFinite(height) ? height : profile.flight().seaLevel());
        // A benchmark layout bypasses reentry heating and is discarded on save.
        // Use the normal flight entity so restart and damage tests exercise the real paths.
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT, design(stage));
        var ship = AssembledShipEntity.spawn(level, blueprint, new Vec3(x, 200, z), OctahedralGroup.IDENTITY, null);
        if (ship == null) return 0;
        ship.addTag("bsp_recovery_trial");
        var flight = ship.activeFlight();
        BooleanSupplier lease = () -> !ship.isRemoved();
        if (flight == null || flight.claimRemote(lease) != ShipFlightControl.RemoteResult.CONNECTED) {
            ship.discard();
            return 0;
        }
        flight.setMotion(new SableShipFlight.Motion(new Vec3(x, y, z), new Vec3(vx, vy, 0),
                new Quaterniond().rotationZ(-Math.atan2(vx, vy)), Vec3.ZERO));
        flight.setEngines(true);
        flight.setThrottle(ShipFlightControl.ThrottleMode.DIRECT, 0);
        if (flight.telemetry().stage() < 0) flight.requestStage();
        ACTIVE.add(new Run(ship, lease, mode, index, target, ground, z));
        LOGGER.info("RECOVERY START mode={} index={} id={} target=({}, {}, {}) state={}",
                mode, index, ship.getUUID(), target, ground, z, flight.telemetry());
        return 1;
    }

    private static ShipDesign design(Stage stage) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = -1; x <= 1; ++x) {
            for (int z = -1; z <= 1; ++z) {
                boolean corner = x != 0 && z != 0;
                boolean center = x == 0 && z == 0;
                var base = new BlockPos(x, 0, z);
                blocks.put(base, (center ? BlockSpaceProgram.PROBE_CORE.get() : corner
                        ? BlockSpaceProgram.COMBUSTION_CHAMBER.get() : BlockSpaceProgram.LANDING_LEG.get()).defaultBlockState());
                if (corner) blocks.put(base.below(), BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
                for (int y = 1; y <= 4; ++y) {
                    blocks.put(base.above(y), (y <= 2 || y == 3 && corner ? BlockSpaceProgram.FUEL_TANK.get()
                            : y == 3 && center ? BlockSpaceProgram.BATTERY.get() : Blocks.IRON_BLOCK).defaultBlockState());
                }
            }
        }
        if (stage.fork()) {
            blocks.put(new BlockPos(0, 4, 2), Blocks.OAK_PLANKS.defaultBlockState());
            blocks.put(new BlockPos(0, 4, -2), Blocks.OAK_PLANKS.defaultBlockState());
        }
        var node = ShipDesign.Node.hull(HullRegion.capture(blocks, BlockPos.ZERO), BlockPos.ZERO).withStages(0, -1);
        return new ShipDesign(List.of(node), List.of(), 1);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ACTIVE.removeIf(Run::tick);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        ACTIVE.forEach(run -> run.release("shutdown"));
        ACTIVE.clear();
    }

    private static final class Run {
        final AssembledShipEntity ship;
        final BooleanSupplier lease;
        final String mode;
        final int index;
        final double target;
        final int ground;
        final double z;
        final Stage stage;
        final BoosterRecovery pilot;
        Phase phase;
        int tick;
        double aligned;
        long lastReport = -1;
        boolean legs;
        boolean settling;

        Run(AssembledShipEntity ship, BooleanSupplier lease, String mode, int index, double target, int ground, double z) {
            this.ship = ship;
            this.lease = lease;
            this.mode = mode;
            this.index = index;
            this.target = target;
            this.ground = ground;
            this.z = z;
            this.stage = new Stage(mode.equals("fork"));
            this.pilot = new BoosterRecovery(target, BoosterRecovery.RESERVE);
        }

        boolean tick() {
            var flight = ship.activeFlight();
            if (ship.isRemoved() || flight == null || tick >= 3600) return release("lost-or-timeout");
            var t = flight.telemetry();
            var level = (ServerLevel) ship.level();
            var velocity = t.velocity();
            var position = t.position();
            var report = ship.landingReport();
            double h = position.y - ground - stage.contactHeight();
            double rho = t.planet().seaLevelDensity() * t.planet().relativeDensityAt(position.y);
            if (report != null && report.gameTime() != lastReport) {
                lastReport = report.gameTime();
                var expected = velocity.y >= 0 ? report : LandingReport.sample(level,
                        PlanetFlightProperties.profile(t.dimension()), position, velocity, stage.coastArea() / t.mass());
                aligned = expected == null ? report.impact().x : expected.impact().x;
            }
            var command = pilot.command(new Observation(tick / 20.0, position.x, h, velocity.x, velocity.y,
                    -Math.toRadians(t.attitude().roll()), t.gravity(), rho * velocity.lengthSqr() * 0.5,
                    t.availableThrust() / t.mass(), t.fuel(), report == null ? position.x : report.impact().x,
                    report == null ? 0 : report.seconds(), aligned, tick > 40 && t.landed(),
                    ship.isVehicle() || t.electric() <= 0 || tick > 40 && report == null && !t.landed()));
            if (phase != command.phase() || tick % 100 == 0 || h < 12 && tick % 5 == 0) {
                phase = command.phase();
                LOGGER.info("RECOVERY STEP mode={} index={} phase={} tick={} h={} error={} vx={} vy={} roll={} "
                                + "fuel={} available={} terrain={} legs={}", mode, index, phase, tick, h,
                        Math.hypot(target - position.x, z - position.z), velocity.x, velocity.y, t.attitude().roll(),
                        t.fuel(), t.availableThrust(), level.hasChunkAt(BlockPos.containing(position)), t.landingLegs());
            }
            ++tick;
            if (phase == Phase.ABORTED || phase == Phase.LANDED) {
                return release(phase.name().toLowerCase(Locale.ROOT));
            }
            // Continuing to regulate descent at contact unloads the suspension and
            // prevents the stationary detector from ever seeing sustained support.
            if (!settling && phase == Phase.LAND && h <= 0.10 && Math.abs(velocity.y) <= 1.5
                    && velocity.horizontalDistance() <= 2
                    && t.landingLegs() == ShipFlightControl.LandingLegStatus.DEPLOYED) {
                settling = true;
                LOGGER.info("RECOVERY SETTLE index={} tick={} h={} speed={}", index, tick, h, velocity);
            }
            flight.holdAttitude(0, 0, settling ? 0 : -Math.toDegrees(command.tilt()));
            flight.setThrottle(ShipFlightControl.ThrottleMode.DIRECT, settling ? 0 : command.throttle());
            if (!legs && command.legs() && !stage.fork()) legs = flight.setLandingLegs(true);
            return false;
        }

        boolean release(String reason) {
            var flight = ship.activeFlight();
            if (flight != null && !ship.isRemoved()) {
                flight.setThrottle(ShipFlightControl.ThrottleMode.DIRECT, 0);
                flight.releaseRemote(lease);
            }
            LOGGER.info("RECOVERY END mode={} index={} id={} reason={} tick={}", mode, index, ship.getUUID(), reason, tick);
            return true;
        }
    }
}
