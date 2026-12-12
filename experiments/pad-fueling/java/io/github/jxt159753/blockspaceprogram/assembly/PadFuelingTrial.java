package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.joml.Vector3d;
import org.slf4j.Logger;

/** Dedicated-server experiment for #453. Only the generated test pad and ships participate. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class PadFuelingTrial {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final BlockPos INLET = new BlockPos(34, 100, 34);
    private static PadFuelingTrial current;
    private final ServerLevel level;
    private final String mode;
    private final Set<BlockPos> pads = new HashSet<>();
    private final List<Craft> ships = new ArrayList<>();
    private final PadFlow flow = new PadFlow();
    private final FluidTank supply = new FluidTank(1000, stack -> RocketFuel.lookup(stack.getFluid()) != null);
    private final boolean sable = ModList.get().isLoaded("sable");
    private boolean forced;
    private int age;
    private int elapsed;
    private int accepted;
    private int departed = -1;

    private PadFuelingTrial(ServerLevel level, String mode) {
        this.level = level;
        this.mode = mode;
    }

    @SubscribeEvent
    public static void capability(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, blockEntity, side) ->
                current != null && current.level == level && current.pads.contains(pos) ? current.supply : null,
                BlockSpaceProgram.LAUNCH_PAD.get());
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var command = Commands.literal("bsp_pad_fuel_trial").requires(source -> source.hasPermission(2));
        for (String mode : List.of("single", "pair", "liftoff")) {
            command.then(Commands.literal(mode).executes(context -> {
                var source = context.getSource();
                if (current != null || (mode.equals("liftoff") && !ModList.get().isLoaded("sable"))) {
                    source.sendFailure(Component.literal("Trial already running, or liftoff requires Sable."));
                    return 0;
                }
                current = new PadFuelingTrial(source.getServer().overworld(), mode);
                try {
                    current.prepare();
                    return 1;
                } catch (RuntimeException ex) {
                    current.finish("aborted");
                    source.sendFailure(Component.literal(ex.toString()));
                    return 0;
                }
            }));
        }
        event.getDispatcher().register(command);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        if (current != null) current.finish("stopped");
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (current == null) return;
        try {
            current.runTick();
        } catch (RuntimeException ex) {
            LOGGER.error("PAD_FUEL trial error", ex);
            current.finish("aborted");
        }
    }

    private void prepare() {
        forced = level.setChunkForced(2, 2, true);
        for (var pos : BlockPos.betweenClosed(INLET, INLET.offset(10, 10, 4))) {
            if (!level.isEmptyBlock(pos)) throw new IllegalStateException("Trial area occupied at " + pos);
        }
        for (var pos : BlockPos.betweenClosed(INLET, INLET.offset(10, 0, 4))) {
            level.setBlockAndUpdate(pos, BlockSpaceProgram.LAUNCH_PAD.get().defaultBlockState());
            pads.add(pos.immutable());
        }
        var handler = level.getCapability(Capabilities.FluidHandler.BLOCK, INLET, Direction.DOWN);
        if (handler == null || handler.fill(new FluidStack(Fluids.WATER, 1), FluidAction.SIMULATE) != 0) {
            throw new IllegalStateException("Missing pad capability or accepted water");
        }
        var design = design();
        spawn(design, INLET.offset(1, 1, 1));
        if (mode.equals("pair")) spawn(design, INLET.offset(7, 1, 1));
        LOGGER.info("PAD_FUEL begin mode={} sable={} pads={} capacity={} water=refused",
                mode, sable, pads.size(), design.fuelCapacity());
    }

    private static ShipDesign design() {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(2, 0, 2))) {
            blocks.put(pos.immutable(), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        }
        var engine = new BlockPos(1, 0, 1);
        blocks.put(engine, BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
        blocks.put(engine.above(), BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState());
        blocks.put(engine.above(2), BlockSpaceProgram.SEPARATOR_TANK.get().defaultBlockState());
        blocks.put(engine.above(3), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        blocks.put(engine.above(3).east(), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        blocks.put(engine.above(3).west(), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(engine.above(3)),
                HullAssembly.AttachedParts.EMPTY, Map.of(), 64, 8, false, true, (m, s, c, b) -> {});
        if (layout.error() != null) throw new IllegalStateException(layout.error().getString());
        return layout.design();
    }

    private void spawn(ShipDesign design, BlockPos origin) {
        var stack = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        stack.set(BlockSpaceProgram.FLIGHT_LAYOUT, design);
        var empty = new ShipPropellantData(ShipPropellantData.encode(new double[design.nodes().size()]), new ListTag());
        var ship = AssembledShipEntity.spawn(level, stack, Vec3.atLowerCornerOf(origin),
                OctahedralGroup.IDENTITY, null, empty);
        if (ship == null) throw new IllegalStateException("Could not spawn trial ship");
        ships.add(new Craft(ship));
    }

    private void runTick() {
        if (++age > 1000 || ships.stream().anyMatch(craft -> craft.ship.isRemoved())) {
            finish("timeout or missing ship");
            return;
        }
        if (age < 40) return;
        var touching = sable ? SableShipFlight.onLaunchPads(level, pads) : List.<AssembledShipEntity>of();
        var eligible = new ArrayList<Craft>();
        for (var craft : ships) {
            craft.read();
            boolean contact = sable ? touching.contains(craft.ship) : craft.staticContact(pads);
            boolean ready = contact && (!sable || craft.ship.activeFlight().isLandedAndStationary());
            if (ready) eligible.add(craft);
            if (mode.equals("liftoff") && elapsed >= 80 && !contact && departed < 0) departed = elapsed;
        }
        if (elapsed == 0) {
            if (eligible.size() != ships.size()) return;
            report(0, eligible.size());
        }
        var fuel = BlockSpaceProgram.FUEL.get();
        var mapping = RocketFuel.lookup(fuel);
        if (mapping == null) throw new IllegalStateException("No mapping for trial fuel");
        var deficits = eligible.stream().mapToDouble(Craft::missing).toArray();
        double missing = Arrays.stream(deficits).sum();
        int offered = flow.offer(50, mapping.kgPerMb(), missing);
        if (offered > 0) {
            // Creative supply pushes into the real block capability, not directly into a ship.
            var handler = level.getCapability(Capabilities.FluidHandler.BLOCK, INLET, Direction.DOWN);
            int amount = handler.fill(new FluidStack(fuel, offered), FluidAction.EXECUTE);
            var drained = supply.drain(amount, FluidAction.EXECUTE);
            accepted += drained.getAmount();
            var shares = PadFlow.shares(drained.getAmount() * mapping.kgPerMb(), deficits);
            for (int i = 0; i < shares.length; i++) eligible.get(i).fill(shares[i]);
        }
        ++elapsed;
        if (elapsed % 20 == 0 || (mode.equals("liftoff") && elapsed >= 78 && elapsed <= 90)) {
            report(offered, eligible.size());
        }
        if (mode.equals("liftoff")) {
            if (elapsed == 80) ships.getFirst().ship.activeFlight().setThrottle(ShipFlightControl.ThrottleMode.VERTICAL_SPEED, 3);
            if (elapsed == 120) finish(departed >= 0 ? "departed" : "liftoff failed");
        } else if (ships.stream().allMatch(craft -> craft.missing() < 1e-8)) {
            if (elapsed % 20 != 0) report(offered, eligible.size());
            finish("full");
        }
    }

    private void report(int offered, int eligible) {
        int number = 0;
        for (var craft : ships) {
            LOGGER.info("PAD_FUEL {} tick={} eligible={} offered={} totalMb={} ship={} kg={} {}",
                    mode, elapsed, eligible, offered, accepted, ++number, Arrays.toString(craft.amounts), craft.stats());
        }
    }

    private void finish(String reason) {
        LOGGER.info("PAD_FUEL end mode={} result={} ticks={} totalMb={} departureTick={}", mode, reason, elapsed, accepted, departed);
        for (var craft : ships) if (!craft.ship.isRemoved()) craft.ship.removeFromWrenchOrCommand();
        for (var pad : pads) if (level.getBlockState(pad).is(BlockSpaceProgram.LAUNCH_PAD.get())) level.removeBlock(pad, false);
        if (forced) level.setChunkForced(2, 2, false);
        current = null;
    }

    private static final class Craft {
        private final AssembledShipEntity ship;
        private final double[] capacity;
        private final double[] amounts;
        private final FlightAccess flight;

        Craft(AssembledShipEntity ship) {
            this.ship = ship;
            capacity = ship.design().nodes().stream().mapToDouble(StagePerformance::fuelCapacity).toArray();
            amounts = new double[capacity.length];
            flight = ship.activeFlight() == null ? null : new FlightAccess(ship.activeFlight());
            if (flight == null) fill(0);
        }

        boolean staticContact(Set<BlockPos> pads) {
            for (var node : ship.design().nodes()) {
                if (node.hull() != null && !node.hull().positionsMatch(cell ->
                        !pads.contains(ship.blockPosition().offset(node.hullOrigin()).offset(cell).below()))) return true;
            }
            return false;
        }

        void read() {
            if (flight == null) return;
            var current = ship.activeFlight().savePropellant().fuel();
            for (int i = 0; i < amounts.length; i++) amounts[i] = current.getDouble(i);
            flight.observe();
        }

        double missing() {
            return Math.max(0, ship.design().fuelCapacity() - Arrays.stream(amounts).sum());
        }

        void fill(double kg) {
            PadFlow.distribute(amounts, capacity, kg);
            if (flight != null) {
                flight.apply(amounts);
            } else {
                // No simulated body exists. Publish the same total on the static ship for this trial.
                ship.setFlightStatus((float) Arrays.stream(amounts).sum(), ship.design().electricCapacity(),
                        ship.activeStage(), false, ShipFlightControl.AttitudeMode.MANUAL);
            }
        }

        String stats() {
            return flight == null ? "staticKg=" + ship.fuel() : flight.stats();
        }
    }

    /** Keep all Sable-only types and private access in this opt-in experiment. */
    private static final class FlightAccess {
        private final SableShipFlight flight;
        private final ShipFlightState state;
        private final ShipCollisionBody body;
        private final SableShipJoints joints;
        private final Method setFuel;
        private Vector3d anchor;
        private double peakMotion;
        private double peakSpeed;
        private double peakLift;

        FlightAccess(SableShipFlight flight) {
            this.flight = flight;
            try {
                var stateField = SableShipFlight.class.getDeclaredField("state");
                var jointField = SableShipFlight.class.getDeclaredField("joints");
                stateField.setAccessible(true);
                jointField.setAccessible(true);
                state = (ShipFlightState) stateField.get(flight);
                joints = (SableShipJoints) jointField.get(flight);
                body = joints.root();
                setFuel = ShipFlightState.class.getDeclaredMethod("setFuel", int.class, double.class);
                setFuel.setAccessible(true);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }

        void apply(double[] amounts) {
            try {
                for (int i = 0; i < amounts.length; i++) setFuel.invoke(state, i, amounts[i]);
                state.commitFuelMass(joints);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }

        void observe() {
            var origin = body.plotOrigin();
            var point = body.subLevel().logicalPose().transformPosition(new Vector3d(origin.getX(), origin.getY(), origin.getZ()));
            if (anchor == null) anchor = new Vector3d(point);
            peakMotion = Math.max(peakMotion, point.distance(anchor));
            peakLift = Math.max(peakLift, point.y() - anchor.y());
            peakSpeed = Math.max(peakSpeed, flight.motion().velocity().length());
        }

        String stats() {
            var mass = body.subLevel().getMassTracker();
            var origin = body.plotOrigin();
            var center = new Vector3d(mass.getCenterOfMass()).sub(origin.getX(), origin.getY(), origin.getZ());
            return String.format(Locale.ROOT,
                    "mass=%.6f center=(%.6f,%.6f,%.6f) maxMotion=%.8f maxLift=%.8f maxSpeed=%.8f",
                    mass.getMass(), center.x, center.y, center.z, peakMotion, peakLift, peakSpeed);
        }
    }
}
