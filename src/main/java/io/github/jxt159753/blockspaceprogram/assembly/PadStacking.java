package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Server-owned preview. The confirmation packet supplies stage assignments, never a ship or resource amounts. */
final class PadStacking {
    private final HullAssembly.Target pad;
    private final InteractionHand hand;
    private final ItemStack blueprint;
    private final AssembledShipEntity source;
    private final SableShipFlight flight;
    private final ShipDesign recovered;
    private final BlockPos origin;
    private final int lift;
    private final OctahedralGroup rotation;
    private final StackedAssembly layout;

    private PadStacking(HullAssembly.Target pad, InteractionHand hand, ItemStack stack, AssembledShipEntity source,
            SableShipFlight flight, ShipDesign upper) {
        this.pad = pad;
        this.hand = hand;
        this.blueprint = stack.copy();
        this.source = source;
        this.flight = flight;
        this.recovered = source.design();
        this.origin = flight.stackOrigin();
        this.rotation = flight.stackRotation();
        this.layout = new StackedAssembly(recovered, rotation, upper);
        this.lift = clearLift();
    }

    // Only an obstruction under the recovered ship may move the stack up. The payload must fit as previewed.
    private int clearLift() {
        var level = pad.level();
        return ShipDisassembly.firstClearLift(offset -> layout.recoveredCells().allMatch(cell -> {
            var pos = origin.above(offset).offset(cell);
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;
            var block = level.getBlockState(pos);
            return block.isAir() || block.canBeReplaced();
        }));
    }

    private Vec3 position() {
        return Vec3.atLowerCornerOf(origin.above(lift));
    }

    /** A null result delegates to the ordinary launch, including its command-node check. */
    @Nullable
    static Boolean open(ServerPlayer player, BlockPos pad, InteractionHand hand, ShipDesign upper) {
        var ships = onPad(player.serverLevel(), pad);
        if (ships.isEmpty()) return null;
        if (ships.size() > 1) return reject(player, message("stack_multiple"));
        var ship = ships.getFirst();
        var flight = ship.activeFlight();
        if (flight == null) return reject(player, changed());
        var rejection = flight.stackRejection(player);
        if (rejection != null) return reject(player, rejection);
        if (!upper.isSaveableBlueprint()) return reject(player, message("blueprint"));
        if (!AssemblyNetworking.supportsHullPreview(player)) {
            return reject(player, ShipDisassembly.message("hull_preview_requires_client"));
        }
        var target = new HullAssembly.Target(player.serverLevel(), pad, Vec3.atCenterOf(pad));
        var stack = new PadStacking(target, hand, player.getItemInHand(hand), ship, flight, upper);
        var result = stack.preview(player, Map.of());
        if (result.error() != null) return reject(player, result.error());
        AssemblyMenu.openHull(player, target, result.snapshot(), stack);
        return true;
    }

    private static List<AssembledShipEntity> onPad(ServerLevel level, BlockPos start) {
        if (!level.getBlockState(start).is(BlockSpaceProgram.LAUNCH_PAD.get())) return List.of();
        return SableShipFlight.onLaunchPads(level, connectedPads(level, start));
    }

    static Set<BlockPos> connectedPads(ServerLevel level, BlockPos start) {
        var wrapping = WorldWrapping.in(level);
        Set<BlockPos> pads = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start);
        pads.add(start);
        while (!queue.isEmpty()) {
            var pos = queue.remove();
            for (var direction : Direction.values()) {
                var next = wrapping.fold(pos.relative(direction));
                if (!pads.contains(next) && level.hasChunkAt(next)
                        && level.getBlockState(next).is(BlockSpaceProgram.LAUNCH_PAD.get())) {
                    queue.add(next);
                    pads.add(next);
                }
            }
        }
        return pads;
    }

    double recoveredFuel() {
        return source.propellant().fuel();
    }

    int plane() {
        return layout.plane();
    }

    private ShipDesign upper() {
        return blueprint.get(BlockSpaceProgram.SHIP_DESIGN);
    }

    @Nullable
    private Component sourceRejection(ServerPlayer player) {
        if (!pad.canUse(player) || !ItemStack.matches(blueprint, player.getItemInHand(hand))
                || source.activeFlight() != flight || source.isRemoved() || !recovered.equals(source.design())) {
            return changed();
        }
        var rejection = flight.stackRejection(player);
        if (rejection != null) return rejection;
        if (rotation != flight.stackRotation() || !origin.equals(flight.stackOrigin()) || lift != clearLift()) {
            return changed();
        }
        return null;
    }

    HullAssembly.Inspection inspect(ServerPlayer player, Map<BlockPos, Direction.Axis> seams) {
        var rejection = sourceRejection(player);
        if (rejection != null) return new HullAssembly.Inspection(null, rejection);
        var ships = onPad(pad.level(), pad.start());
        if (ships.size() > 1) return new HullAssembly.Inspection(null, message("stack_multiple"));
        if (ships.isEmpty() || ships.getFirst() != source) return new HullAssembly.Inspection(null, changed());
        return preview(player, seams);
    }

    private HullAssembly.Inspection preview(ServerPlayer player, Map<BlockPos, Direction.Axis> seams) {
        if (lift < 0) return new HullAssembly.Inspection(null, message("blocked"));
        if (!pad.canUse(player) || layout.recoveredCells().anyMatch(cell ->
                !pad.level().mayInteract(player, origin.above(lift).offset(cell)))) {
            return new HullAssembly.Inspection(null, ShipDisassembly.message("world_permission"));
        }
        var result = layout.inspect(seams, ShipServerConfig.MAX_HULL_BLOCKS.get());
        if (result.error() != null) return result;
        var snapshot = result.snapshot();
        var design = snapshot.design();
        if (!design.isValid() || design.flightLayoutBytes(player.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            return new HullAssembly.Inspection(null, ShipDisassembly.message("hull_layout_limit"));
        }
        var rejection = ShipFacilityLimits.checkLaunch(player, snapshot.interstages().isEmpty() ? design
                : Interstage.preview(design, snapshot.interstages(), Set.of()).design());
        if (rejection != null) return new HullAssembly.Inspection(null, rejection);
        if (!LaunchPadBlock.clear(pad.level(), design, position(), true, source)) {
            return new HullAssembly.Inspection(null, message("blocked"));
        }
        return result;
    }

    @Nullable
    Component assemble(ServerPlayer player, ShipDesign design) {
        var rejection = ShipFacilityLimits.checkLaunch(player, design);
        if (rejection != null) return rejection;
        var level = pad.level();
        var payment = player.hasInfiniteMaterials() ? null : LaunchPayment.plan(level, pad.start(), player, upper());
        if (payment != null && payment.shortage() != null) return payment.shortage();
        var output = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        output.set(BlockSpaceProgram.FLIGHT_LAYOUT, design);
        var saved = flight.savePropellant();
        // Keep the original body until both the spawn and the debit succeed, as entity join can be cancelled.
        var ship = AssembledShipEntity.spawn(level, output, position(), OctahedralGroup.IDENTITY,
                player.getUUID(), layout.propellant(design, saved, ShipServerConfig.supplyFuel(), ShipServerConfig.supplyPower()));
        if (ship == null) return message("spawn");
        if (ship.isRemoved() || ship.activeFlight() == null || sourceRejection(player) != null
                || !saved.equals(flight.savePropellant())) {
            ship.discard();
            return changed();
        }
        if (payment != null && !payment.commit(player)) {
            ship.discard();
            return message("payment_changed");
        }
        ship.rememberLaunchPad(pad.start());
        flight.removeWithStandingPlayers();
        ship.activeFlight().initializeLandingLegs();
        player.displayClientMessage(message("stack_success"), true);
        return null;
    }

    private static boolean reject(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
        return false;
    }

    private static Component changed() {
        return message("stack_changed");
    }

    static Component message(String key) {
        return Component.translatable("launch.blockspaceprogram." + key);
    }
}
