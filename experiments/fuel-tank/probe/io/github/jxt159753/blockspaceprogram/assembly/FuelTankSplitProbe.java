package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.experiment.fueltank.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.experiment.fueltank.FuelTankExperiment;
import io.github.jxt159753.blockspaceprogram.experiment.fueltank.TankShape;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Replays the same Sable stage with the model joint open or capped at capture time. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class FuelTankSplitProbe {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static AssembledShipEntity ship;
    private static AssembledShipEntity fragment;
    private static int burnTicks;
    private static boolean capped;

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (ModList.get().isLoaded("sable")) {
            event.getDispatcher().register(Commands.literal("bsp_tank_split").requires(source -> source.hasPermission(2))
                    .then(Commands.literal("raw").executes(context -> launch(context.getSource().getPlayerOrException(), false)))
                    .then(Commands.literal("capped").executes(context -> launch(context.getSource().getPlayerOrException(), true))));
        }
    }

    private static int launch(ServerPlayer player, boolean capJoint) {
        if (ship != null) {
            ship.discard();
        }
        if (fragment != null) {
            fragment.discard();
            fragment = null;
        }
        capped = capJoint;
        ShipDesign layout = design();
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT, layout);
        Vec3 origin = Vec3.atLowerCornerOf(player.blockPosition()).add(0, 6, 0);
        ship = AssembledShipEntity.spawn(player.serverLevel(), blueprint, origin, PartPose.ROOT.rotation(), player.getUUID());
        if (ship == null || ship.flightControl() == null) {
            LOGGER.error("Could not spawn the Sable fuel tank trial");
            return 0;
        }
        report("Launch");
        burnTicks = 100;
        ship.flightControl().setThrottle(ShipFlightControl.ThrottleMode.DIRECT, 1);
        return 1;
    }

    private static ShipDesign design() {
        var lower = tanks(BlockPos.ZERO, DyeColor.ORANGE);
        var upper = tanks(BlockPos.ZERO.above(2), DyeColor.WHITE);
        lower.put(new BlockPos(0, -1, 0), BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState());
        lower.put(new BlockPos(0, -2, 0), BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
        lower.put(new BlockPos(-1, 1, 0), BlockSpaceProgram.SEPARATION_INTERFACE.get().defaultBlockState());
        upper.put(new BlockPos(-1, 2, 0), Blocks.IRON_BLOCK.defaultBlockState());
        upper.put(new BlockPos(0, 4, 0), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var combined = new LinkedHashMap<>(lower);
        combined.putAll(upper);
        var states = FuelTankBlock.reconnect(combined, (a, b) -> capped && (a.getY() < 2) != (b.getY() < 2));
        lower.replaceAll((pos, state) -> states.get(pos));
        upper.replaceAll((pos, state) -> states.get(pos));

        var hull = HullRegion.capture(lower, BlockPos.ZERO);
        var root = ShipDesign.Node.hull(HullRegion.capture(upper, BlockPos.ZERO), BlockPos.ZERO);
        var booster = new ShipDesign.Node(null, PartPose.ROOT, 0, -1, hull);
        // The ordinary separation interface supplies the valid cut for this two-node layout.
        var cut = new ShipDesign.CutFace(new BlockPos(-1, 2, 0), Direction.DOWN);
        var joint = new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.DOWN, cut.center()),
                new ShipDesign.Endpoint(1, -1, Direction.UP, cut.center()), true, true, 1, List.of(cut));
        return new ShipDesign(List.of(root, booster), List.of(joint), 2);
    }

    private static Map<BlockPos, BlockState> tanks(BlockPos base, DyeColor color) {
        var raw = new LinkedHashMap<BlockPos, BlockState>();
        var id = ResourceLocation.fromNamespaceAndPath(FuelTankExperiment.ID, "fuel_tank");
        var state = BuiltInRegistries.BLOCK.get(id).defaultBlockState().setValue(FuelTankBlock.SHAPE, TankShape.ROUNDED)
                .setValue(FuelTankBlock.COLOR, color);
        for (var pos : BlockPos.betweenClosed(base, base.offset(1, 1, 1))) {
            raw.put(pos.immutable(), state);
        }
        return raw;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (ship != null && ship.isAlive() && burnTicks > 0 && --burnTicks == 0) {
            ship.flightControl().setThrottle(ShipFlightControl.ThrottleMode.DIRECT, 0);
            report("After burn");
            ship.flightControl().requestStage();
        }
    }

    @SubscribeEvent
    public static void stage(ShipFlightEvent event) {
        if (event.ship() != ship || event.separatedShipIds().isEmpty()) {
            return;
        }
        var level = (ServerLevel) ship.level();
        fragment = (AssembledShipEntity) level.getEntity(event.separatedShipIds().getFirst());
        LOGGER.info("Split capped={} upperFuel={} upperCutCaps={} lowerFuel={} lowerCutCaps={}",
                capped, ship.propellant().fuel(), caps(ship, Direction.DOWN),
                fragment.propellant().fuel(), caps(fragment, Direction.UP));
    }

    private static int caps(AssembledShipEntity fragment, Direction face) {
        var total = new int[1];
        var node = fragment.design().nodes().getFirst();
        var level = (ServerLevel) fragment.level();
        node.hull().forEach((pos, material) -> {
            var state = level.getBlockState(fragment.blockPosition().offset(node.hullOrigin()).offset(pos));
            if (state.getBlock() instanceof FuelTankBlock && !FuelTankBlock.connected(state, face)) {
                total[0]++;
            }
        });
        return total[0];
    }

    private static void report(String step) {
        var plot = (ServerSubLevel) Sable.HELPER.getContaining(ship);
        double localCenterY = plot.getMassTracker().getCenterOfMass().y() - ship.blockPosition().getY();
        LOGGER.info("{} capped={} fuelByNode={} localCenterY={}", step, capped,
                ship.activeFlight().savePropellant().fuel(), localCenterY);
    }
}
