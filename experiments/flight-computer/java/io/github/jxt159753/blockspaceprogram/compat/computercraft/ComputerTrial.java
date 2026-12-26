package io.github.jxt159753.blockspaceprogram.compat.computercraft;

import static io.github.jxt159753.blockspaceprogram.BlockSpaceProgram.MOD_ID;
import static net.minecraft.commands.Commands.literal;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ComputerFixture;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightEvent;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import io.github.jxt159753.blockspaceprogram.orbit.AscentExperiment;
import io.github.jxt159753.blockspaceprogram.orbit.DockingExperiment;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** A single test pilot in a disposable dedicated server world, started explicitly by an operator. */
@EventBusSubscriber(modid = MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ComputerTrial {
    static final Logger LOG = LogUtils.getLogger();
    private static ComputerTrial run;
    private static boolean restoring = true;
    private static boolean placedPad;
    private static final String RESTORE = "bsp588Restore";

    private final ServerPlayer player;
    final String profile;
    final int start;
    AssembledShipEntity ship;
    BlockEntity computer;
    CompoundTag saved;
    int computerId = -1;
    int boots;
    int rebuilt;
    boolean finished;
    private boolean checkpoint;
    final AscentExperiment ascent = new AscentExperiment();
    DockingExperiment docking;
    double deltaV;
    long integrationNanos;
    private String lastPhase = "";
    private int flightStart;
    private boolean profiling;
    private final List<UUID> fragments = new ArrayList<>();
    private final StringBuilder trace = new StringBuilder(
            "tick,step,phase,space,altitude,ap,pe,inclination,pitch,throttle,stage,fuel,deltaV,pressure,ready,nanos,burn,integrationNanos\n");

    ComputerTrial(ServerPlayer player, String profile) {
        this.player = player;
        this.profile = profile;
        start = player.getServer().getTickCount();
    }

    private ComputerTrial(AssembledShipEntity restored) {
        player = null;
        profile = "restored";
        ship = restored;
        start = restored.getServer().getTickCount();
    }

    static ComputerTrial active() {
        return run;
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        if (available()) event.enqueueWork(SableTrialRecorder::register);
    }

    @SubscribeEvent
    public static void transition(ShipFlightEvent event) {
        if (run != null && run.ship == event.ship()) {
            run.fragments.addAll(event.separatedShipIds());
            LOG.info("BSP588 transition {} tick={} stage={} fuel={} fragments={}", event.kind(),
                    run.ship.getServer().getTickCount(), event.stage(), event.fuel(), event.separatedShipIds());
        }
    }

    @SubscribeEvent
    public static void capabilities(RegisterCapabilitiesEvent event) {
        if (available()) TestPeripheral.register(event);
    }

    private static boolean available() {
        return ModList.get().isLoaded("computercraft") && ModList.get().isLoaded("sable");
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (!available()) return;
        var root = literal("bsp588").requires(source -> source.hasPermission(2));
        for (String profile : new String[] {"latency", "manual", "low", "high", "serial", "parallel", "reload",
                "front", "side", "rear"}) {
            root.then(literal(profile).executes(context -> {
                var server = context.getSource().getServer();
                var players = server.getPlayerList().getPlayers();
                if (run != null || players.size() != 1) return 0;
                run = new ComputerTrial(players.getFirst(), profile);
                LOG.info("BSP588 started {}", profile);
                return 1;
            }));
        }
        root.then(literal("stop").executes(context -> {
            if (run != null) run.finished = true;
            return 1;
        }));
        event.getDispatcher().register(root);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        run = null;
        restoring = true;
        placedPad = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) {
        if (run == null && restoring && available()) {
            for (var ship : SableShipFlight.activeShips(event.getServer().overworld())) {
                if (ship.getPersistentData().getBoolean(RESTORE)) {
                    restoring = false;
                    ship.getPersistentData().remove(RESTORE);
                    run = new ComputerTrial(ship);
                    break;
                }
            }
        }
        if (run == null) return;
        try {
            if (run.ship != null && run.computer == null) run.connect();
            run.step(event.getServer());
        } catch (Exception error) {
            LOG.error("BSP588 failed {}", run.profile, error);
            run.finished = true;
        }
        if (run.finished) {
            if (run.ascent.orbit() != null || run.docking != null) run.save();
            if (run.ship != null && !run.profile.equals("manual") && !run.profile.equals("reload")
                    && !run.profile.equals("restored")) run.clearFixtures(event.getServer());
            LOG.info("BSP588 done {}", run.profile);
            run = null;
        }
    }

    private void step(MinecraftServer server) {
        int elapsed = server.getTickCount() - start;
        boolean dock = profile.equals("front") || profile.equals("side") || profile.equals("rear");
        if (player == null) {
            if (elapsed == 320 && !finished) throw new IllegalStateException("Lua did not resume after reload");
            return;
        }
        var level = server.overworld();
        if (elapsed == 1) {
            if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
                throw new IllegalStateException("Use empty hands");
            }
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            double y = dock ? 154.0 : profile.equals("parallel") ? 157.0 : 162.0;
            player.teleportTo(level, 0.5, y, -2.5, 0, 0);
            if (ComputerFixture.placePad(level)) placedPad = true;
        }
        if (elapsed == 35) {
            // A long batch can outlast a weather cycle. Only clear our test pad in this session.
            var above = ComputerFixture.PAD.above();
            if (placedPad && level.getBlockState(above).is(Blocks.SNOW)) {
                level.removeBlock(above, false);
                LOG.info("BSP588 cleared snow on the generated pad");
            }
            var design = dock ? ComputerFixture.chaser() : ComputerFixture.rocket(profile.equals("parallel"));
            LOG.info("BSP588 layout mass={} stages={} valid={} fuel={} dv={}", design.fullMass(),
                    design.stageCount(), design.isValid(), design.fuelCapacity(), StagePerformance.calculate(design));
            ship = ComputerFixture.launch(player, design);
            connect();
        }
        if (elapsed == 65) {
            var pos = computer.getBlockPos();
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            var result = player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            LOG.info("BSP588 click result={} menu={} reach={} data={}", result, player.containerMenu.getClass().getName(),
                    player.canInteractWithBlock(pos, 0), computer.saveWithFullMetadata(level.registryAccess()));
        }
        if (elapsed == 105) {
            player.closeContainer();
            if (profile.equals("reload")) {
                if (boots != 1 || !checkpoint) throw new IllegalStateException("Missing preflight checkpoint");
                restoring = false;
                ship.getPersistentData().putBoolean(RESTORE, true);
                finished = true;
                return;
            }
            if (!ship.activeFlight().board(player)) throw new IllegalStateException("Unable to board");
        }
        if (elapsed > 65 && ship != null) {
            if (dock && elapsed == 120) {
                trace.setLength(0);
                trace.append("tick,step,phase,x,y,z,distance,speed,gap,angle,closing,axial,lateral,radius,rcsFuel\n");
                flightStart = server.getTickCount();
                docking = new DockingExperiment(player, ship, profile);
                ship = docking.ship();
            }
            if (docking != null && docking.merged()) {
                LOG.info("BSP588 docked ticks={} lastGap={} fuel={}", server.getTickCount() - flightStart, docking.clearance(),
                        docking.fuelUsed());
                finished = true;
                return;
            }
            if (ship.activeFlight() == null) {
                ship = find(server, ship.getUUID());
            }
            if (computer.isRemoved() || computer.getLevel() != ship.level()) {
                connect();
            }
            if (saved == null || !saved.getBoolean("On") || !saved.contains("Label")) {
                saved = computer.saveWithFullMetadata(ship.registryAccess());
            }
            if (elapsed == 320 && boots == 0) throw new IllegalStateException("No Lua boot");
            if (docking != null) {
                docking.step(trace, server.getTickCount());
                if (!lastPhase.equals(docking.phase()) || elapsed % 200 == 0) {
                    LOG.info("BSP588 docking {} step={} fuel={} {}", docking.phase(), server.getTickCount() - flightStart,
                            docking.fuelUsed(), docking.telemetry());
                    lastPhase = docking.phase();
                }
                if (elapsed > 5400) throw new IllegalStateException("Docking timeout");
            } else if (elapsed >= 120 && !profile.equals("latency")) {
                fly(server.getTickCount());
            }
        }
    }

    private void fly(int tick) {
        if (flightStart == 0) {
            flightStart = tick;
            integrationNanos = 0;
            profiling = Boolean.getBoolean("bsp588.track") && (profile.equals("low") || profile.equals("high"));
            if (profiling) track("start");
        }
        long before = System.nanoTime();
        ascent.step(ship, tick, deltaV, profile.equals("manual"));
        long cost = System.nanoTime() - before;
        var orbit = ascent.orbit();
        var telemetry = ship.flightControl().telemetry();
        var phase = ascent.phase();
        if (!lastPhase.equals(phase) || (tick - flightStart) % 100 == 0) {
            LOG.info("BSP588 flight {} t={} h={} ap={} pe={} pitch={} throttle={} stage={} dv={}", phase,
                    tick - flightStart, orbit.altitude(), orbit.apoapsis(), orbit.periapsis(), orbit.pitch(),
                    telemetry.throttle(), telemetry.stage(), deltaV);
            lastPhase = phase;
        }
        trace.append(tick).append(',').append(tick - flightStart).append(',').append(phase).append(',')
                .append(orbit.space()).append(',').append(orbit.altitude()).append(',').append(orbit.apoapsis()).append(',')
                .append(orbit.periapsis()).append(',').append(orbit.inclination()).append(',').append(orbit.pitch()).append(',')
                .append(telemetry.throttle()).append(',').append(telemetry.stage()).append(',').append(telemetry.fuel())
                .append(',').append(deltaV).append(',').append(ship.dynamicPressure()).append(',').append(ascent.readySince())
                .append(',').append(cost).append(',').append(ascent.burnStatus()).append(',').append(integrationNanos)
                .append('\n');
        integrationNanos = 0;
        if (tick - flightStart > 4500 && !profile.equals("manual")) throw new IllegalStateException("Flight timeout");
    }

    private void track(String command) {
        var server = ship.getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "computercraft track " + command);
    }

    private void save() {
        if (profiling) {
            track("stop");
            track("dump computer_tasks server_tasks");
        }
        var file = Path.of("flight-computer", profile + "-" + ship.getUUID() + ".csv");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, trace.toString());
            LOG.info("BSP588 saved {} deltaV={} boots={}", file, deltaV, boots);
        } catch (IOException error) {
            LOG.error("Could not write {}", file, error);
        }
    }

    private void clearFixtures(MinecraftServer server) {
        if (player.getVehicle() == ship) player.stopRiding();
        player.teleportTo(server.overworld(), 0.5, 162.0, -2.5, 0, 0);
        ship.discard();
        if (docking != null && !docking.target().isRemoved()) docking.target().discard();
        for (var level : server.getAllLevels()) {
            for (var id : fragments) {
                if (level.getEntity(id) instanceof AssembledShipEntity fragment) fragment.discard();
            }
        }
    }

    private static AssembledShipEntity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof AssembledShipEntity entity && entity.activeFlight() != null) return entity;
        }
        throw new IllegalStateException("Unable to find flight " + id);
    }

    private void connect() {
        var level = (ServerLevel) ship.level();
        var pos = ComputerFixture.computerPosition(ship);
        computer = Objects.requireNonNull(level.getBlockEntity(pos));
        rebuilt = level.getServer().getTickCount();
        if (saved != null) computer.loadWithComponents(saved, level.registryAccess());
        level.invalidateCapabilities(pos.above());
        LOG.info("BSP588 connect tick={} ship={} level={} pos={} data={}", rebuilt, ship.getUUID(),
                level.dimension().location(), pos, computer.saveWithFullMetadata(level.registryAccess()));
    }

    void report(int id, int tick, String name, String value) {
        if (computerId >= 0 && id != computerId) throw new IllegalStateException("Computer ID changed");
        computerId = id;
        if (name.equals("boot")) boots++;
        if (name.equals("checkpoint")) checkpoint = true;
        if (name.equals("resume") && profile.equals("restored")) finished = true;
        LOG.info("BSP588 lua {} tick={} id={} sinceRebuild={} value={}", name, tick, id, tick - rebuilt, value);
        if (name.equals("end") || name.equals("error")) finished = true;
    }
}
