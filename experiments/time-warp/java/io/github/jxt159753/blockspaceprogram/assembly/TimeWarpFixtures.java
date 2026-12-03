package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartTemplateRecipe;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Sable-backed fixtures for the opt-in time warp experiment. */
public final class TimeWarpFixtures {
    private static final Vec3 TOP = new Vec3(0.5, 1, 0.5);
    private static final Vec3 BOTTOM = new Vec3(0.5, 0, 0.5);

    private TimeWarpFixtures() {}

    public static boolean canWarpOnGround(ServerPlayer player) {
        var ship = SableShipFlight.carriedShip(player);
        return ship == null || ship.activeFlight().telemetry().landed() && SableShipFlight.isCoasting(player.serverLevel());
    }

    public static Runnable pause(ServerLevel level) {
        var physics = SubLevelContainer.getContainer(level).physicsSystem();
        boolean previous = physics.getPaused();
        physics.setPaused(true);
        return () -> physics.setPaused(previous);
    }

    public static boolean paused(ServerLevel level) {
        return SubLevelContainer.getContainer(level).physicsSystem().getPaused();
    }

    @Nullable
    public static AssembledShipEntity onPad(ServerPlayer player, BlockPos pad, boolean large) {
        var level = player.serverLevel();
        if (!level.isLoaded(pad) || !level.getBlockState(pad).is(BlockSpaceProgram.LAUNCH_PAD.get())) {
            return null;
        }
        var design = large ? twoStage(level) : HandoffTestShip.design(level, false);
        if (!design.isValid()) {
            throw new IllegalStateException("Invalid time warp rocket fixture");
        }
        var origin = Vec3.atLowerCornerOf(pad).add(0, 1 - design.bounds().minY, 0);
        for (var node : design.nodes()) {
            var box = node.bounds().move(origin);
            if (!level.noCollision(box) || SableShipFlight.obstructs(level, box)) {
                return null;
            }
        }
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.SHIP_DESIGN, design);
        var ship = AssembledShipEntity.spawn(level, blueprint, origin, OctahedralGroup.IDENTITY, player.getUUID());
        if (ship != null && !ship.activeFlight().board(player)) {
            ship.discard();
            return null;
        }
        return ship;
    }

    private static ShipDesign twoStage(ServerLevel level) {
        var nodes = new ArrayList<ShipDesign.Node>();
        var links = new ArrayList<ShipDesign.Link>();
        var tankState = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState();
        var tank = single(tankState);
        append(nodes, links, single(BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState()), 0, -1, -1);
        for (int y = -1; y >= -16; y--) {
            append(nodes, links, tank, y, -1, -1);
        }
        append(nodes, links, engine(level, "small_engine"), -17, 1, -1);
        append(nodes, links, single(BlockSpaceProgram.SEPARATION_INTERFACE.get().defaultBlockState()), -18, -1, 0);
        for (int y = -19; y >= -34; y--) {
            append(nodes, links, tank, y, -1, -1);
        }
        append(nodes, links, engine(level, "sea_level_engine"), -36, 0, -1);
        // Four isolated hull nodes keep the blueprint within the baked-part limit.
        int middle = 26;
        for (var side : Direction.Plane.HORIZONTAL) {
            var cell = new BlockPos(0, -middle, 0).relative(side);
            int index = nodes.size();
            nodes.add(ShipDesign.Node.hull(HullRegion.capture(Map.of(cell, tankState), cell), cell));
            var center = Vec3.atCenterOf(BlockPos.ZERO);
            links.add(new ShipDesign.Link(
                    new ShipDesign.Endpoint(index, -1, side.getOpposite(), center.relative(side, -0.5)),
                    new ShipDesign.Endpoint(middle, -1, side, center.relative(side, 0.5)), true, false, -1));
        }
        return new ShipDesign(nodes, links, 2);
    }

    private static void append(List<ShipDesign.Node> nodes, List<ShipDesign.Link> links,
            BakedPart part, int y, int engineStage, int separator) {
        int index = nodes.size();
        if (index != 0) {
            var top = TOP.add(0, part.geometry().size().y - 1, 0);
            links.add(new ShipDesign.Link(new ShipDesign.Endpoint(index - 1, -1, Direction.DOWN, BOTTOM),
                    new ShipDesign.Endpoint(index, separator, Direction.UP, top), true, separator >= 0,
                    separator >= 0 ? 1 : -1));
        }
        nodes.add(new ShipDesign.Node(part, new PartPose(new BlockPos(0, 4 * y, 0), OctahedralGroup.IDENTITY), engineStage));
    }

    private static BakedPart engine(ServerLevel level, String name) {
        var recipe = (PartTemplateRecipe) level.getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, name)).orElseThrow().value();
        return recipe.getResultItem(level.registryAccess()).get(BlockSpaceProgram.PART_DATA);
    }

    private static BakedPart single(BlockState state) {
        return BakedPart.bake(Map.of(BlockPos.ZERO, state)).orElseThrow();
    }
}
