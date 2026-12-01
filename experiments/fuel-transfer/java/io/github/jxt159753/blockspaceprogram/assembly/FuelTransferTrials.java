package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class FuelTransferTrials {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Vec3 BAKED_CENTER = new Vec3(2, 2, 2);
    private static UUID measuredShip;
    private static final long[] TIMES = new long[100];
    private static int measuredTicks;

    private FuelTransferTrials() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!ModList.get().isLoaded("sable")) {
            return;
        }
        event.getDispatcher().register(Commands.literal("bsp_fuel_trial").requires(source -> source.hasPermission(2))
                .then(Commands.literal("pad").executes(context -> pad(context.getSource().getLevel(), false)))
                .then(Commands.literal("wide").executes(context -> pad(context.getSource().getLevel(), true)))
                .then(Commands.literal("dock").executes(context -> dock(context.getSource().getLevel())))
                .then(Commands.literal("read").then(Commands.argument("ship", StringArgumentType.word())
                        .executes(context -> {
                            var ship = find(context);
                            report(ship);
                            return 1;
                        })))
                .then(Commands.literal("start").then(Commands.argument("ship", StringArgumentType.word())
                        .then(Commands.argument("from", IntegerArgumentType.integer(1))
                                .then(Commands.argument("to", IntegerArgumentType.integer(1)).executes(context -> {
                                    var ship = find(context);
                                    var flight = ship.activeFlight();
                                    int from = IntegerArgumentType.getInteger(context, "from") - 1;
                                    int to = IntegerArgumentType.getInteger(context, "to") - 1;
                                    if (!flight.startFuelTransfer(flight.fuelStatus().layout(), from, to)) {
                                        throw new IllegalArgumentException("The trial transfer cannot start");
                                    }
                                    if (ship.getName().getString().equals("FuelWide")) {
                                        measuredShip = ship.getUUID();
                                        measuredTicks = 0;
                                    }
                                    report(ship);
                                    return 1;
                                })))))
                .then(Commands.literal("board").then(Commands.argument("ship", StringArgumentType.word())
                        .then(Commands.argument("seat", IntegerArgumentType.integer(1, 2)).executes(context -> {
                            var player = context.getSource().getPlayerOrException();
                            var ship = find(context);
                            var flight = ship.activeFlight();
                            var at = flight.motion().center().add(0, 4, 0);
                            SableShipFlight.movePlayer(player, player.serverLevel(), at, Vec3.ZERO, 150, 20);
                            return flight.mount(player, new ShipSeat(0, IntegerArgumentType.getInteger(context, "seat") - 1)) ? 1 : 0;
                        })))));
    }

    private static AssembledShipEntity find(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, "ship");
        return SableShipFlight.activeShips(context.getSource().getLevel()).stream()
                .filter(ship -> ship.getName().getString().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No active trial ship named " + name));
    }

    private static int pad(ServerLevel level, boolean wide) {
        int size = wide ? 32 : 3;
        int height = wide ? 4 : 2;
        var upper = tanks(size, height);
        upper.put(new BlockPos(0, height - 1, 0), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        upper.put(new BlockPos(2, height - 1, 0), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var lower = tanks(size, height);
        if (!wide) {
            lower.put(new BlockPos(1, 1, 1), BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState());
            lower.put(new BlockPos(1, 0, 1), BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
        }
        var top = ShipDesign.Node.hull(HullRegion.capture(upper, BlockPos.ZERO), new BlockPos(0, height, 0));
        var bottom = new ShipDesign.Node(null, PartPose.ROOT, wide ? -1 : 0, -1, HullRegion.capture(lower, BlockPos.ZERO));
        var cut = new ShipDesign.CutFace(BlockPos.ZERO, Direction.DOWN);
        var joint = new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.DOWN, cut.center()),
                new ShipDesign.Endpoint(1, -1, Direction.UP, new Vec3(0.5, height, 0.5)), true, true, 1, List.of(cut));
        var design = new ShipDesign(List.of(top, bottom), List.of(joint), 2);
        var origin = new BlockPos(wide ? 64 : 0, 80, 0);
        platform(level, origin, size, size);
        report(spawn(level, design, Vec3.atLowerCornerOf(origin), wide ? "FuelWide" : "FuelPad",
                StagePerformance.fuelCapacity(top), StagePerformance.fuelCapacity(bottom) - (wide ? 2000 : 500)));
        return 1;
    }

    private static Map<BlockPos, BlockState> tanks(int size, int height) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var position : BlockPos.betweenClosed(0, 0, 0, size - 1, height - 1, size - 1)) {
            blocks.put(position.immutable(), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        }
        return blocks;
    }

    private static int dock(ServerLevel level) {
        var origin = new BlockPos(0, 80, 64);
        platform(level, origin, 4, 2);
        var blocks = tanks(4, 4);
        blocks.put(new BlockPos(1, 3, 1), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var baked = BakedPart.bake(blocks).orElseThrow().withScale(0.25F);
        var station = dockDesign(baked, Direction.EAST);
        var tanker = dockDesign(baked, Direction.WEST);
        report(spawn(level, station, Vec3.atLowerCornerOf(origin), "FuelStation",
                StagePerformance.fuelCapacity(station.nodes().getFirst()) - 500));
        report(spawn(level, tanker, Vec3.atLowerCornerOf(origin).add(1.125, 0, 0), "FuelTanker", 1200));
        return 1;
    }

    private static ShipDesign dockDesign(BakedPart sample, Direction face) {
        var connector = new PartConnector(PartConnector.Kind.DOCKING, BAKED_CENTER.relative(face, 2), face, 4, 4, 4);
        var part = new BakedPart(sample.geometry(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                sample.types(), sample.scale(), List.of(connector));
        return new ShipDesign(List.of(new ShipDesign.Node(part, PartPose.ROOT, -1)), List.of(), 1);
    }

    private static void platform(ServerLevel level, BlockPos origin, int width, int depth) {
        for (var pos : BlockPos.betweenClosed(origin.below(), origin.offset(width - 1, -1, depth - 1))) {
            level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
            level.setBlock(pos, BlockSpaceProgram.LAUNCH_PAD.get().defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static AssembledShipEntity spawn(ServerLevel level, ShipDesign design, Vec3 origin, String name, double... fuel) {
        if (!design.isValidLayout()) {
            throw new IllegalArgumentException("Invalid trial layout: " + name);
        }
        var ship = new AssembledShipEntity(BlockSpaceProgram.ASSEMBLED_SHIP.get(), level);
        ship.setCustomName(Component.literal(name));
        var state = new ShipFlightState(design, new ShipPropellantData(ShipPropellantData.encode(fuel), new ListTag()),
                new BitSet(), ShipFlightState.initialStage(design));
        var flight = SableShipFlight.spawn(ship, level, design, state, new Vector3d(origin.x, origin.y, origin.z), new Quaterniond());
        ship.useFlightFragment(design, flight);
        if (!level.addFreshEntity(ship)) {
            flight.removeBodyNow();
            throw new IllegalStateException("Could not add trial ship " + name);
        }
        return ship;
    }

    private static void report(AssembledShipEntity ship) {
        var flight = ship.activeFlight();
        var body = flight.fuelTransferTrialBody();
        var mass = body.subLevel().getMassTracker();
        var origin = body.plotOrigin();
        var center = new Vector3d(mass.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
        var inertia = mass.getInertiaTensor();
        var status = flight.fuelStatus();
        String amounts = status.segments().stream()
                .map(group -> String.format(Locale.ROOT, "%d=%.6f/%.6f", group.id() + 1, group.fuel(), group.capacity()))
                .toList().toString();
        LOGGER.info(String.format(Locale.ROOT,
                "FUEL_TRIAL name=%s uuid=%s tick=%d fuel=%s order=%s mass=%.6f center=(%.6f,%.6f,%.6f) "
                        + "inertia=(%.6f,%.6f,%.6f,%.6f,%.6f,%.6f) deltaV=%.6f",
                ship.getName().getString(), ship.getUUID(), ship.level().getGameTime(), amounts, status.order(),
                mass.getMass(), center.x, center.y, center.z, inertia.m00(), inertia.m11(), inertia.m22(),
                inertia.m01(), inertia.m02(), inertia.m12(), status.deltaV()));
    }

    static void sample(AssembledShipEntity ship, long nanos) {
        if (!ship.getUUID().equals(measuredShip)) {
            return;
        }
        TIMES[measuredTicks++] = nanos;
        if (measuredTicks == TIMES.length) {
            measuredShip = null;
            Arrays.sort(TIMES);
            LOGGER.info(String.format(Locale.ROOT, "FUEL_TRIAL timing ticks=%d median=%.3fms p95=%.3fms max=%.3fms",
                    TIMES.length, (TIMES[49] + TIMES[50]) / 2e6, TIMES[94] / 1e6, TIMES[99] / 1e6));
        }
    }
}
