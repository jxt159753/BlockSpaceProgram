package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartTemplateRecipe;
import io.github.jxt159753.blockspaceprogram.part.ProbeCoreBlockRegistration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class ProbeTrialShip {
    private static final Vec3 BOTTOM = new Vec3(0.5, 0, 0.5);
    private static final Vec3 TOP = new Vec3(0.5, 1, 0.5);

    private ProbeTrialShip() {}

    public static AssembledShipEntity spawn(ServerPlayer owner, String layout) {
        var level = owner.serverLevel().getServer().overworld();
        var core = BuiltInRegistries.BLOCK.get(ProbeCoreBlockRegistration.ID).defaultBlockState();
        var blocks = Map.of(BlockPos.ZERO, core,
                new BlockPos(1, 0, 0), BlockSpaceProgram.RCS_QUAD.get().defaultBlockState(),
                new BlockPos(0, 0, 1), Blocks.IRON_BLOCK.defaultBlockState());
        boolean baked = layout.equals("baked");
        var root = baked ? part(bake(blocks), BlockPos.ZERO, -1)
                : ShipDesign.Node.hull(HullRegion.capture(blocks, BlockPos.ZERO), BlockPos.ZERO);
        var tank = bake(Map.of(BlockPos.ZERO, BlockSpaceProgram.FUEL_TANK.get().defaultBlockState()));
        var recipe = (PartTemplateRecipe) level.getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "small_engine")).orElseThrow().value();
        var engine = recipe.getResultItem(level.registryAccess()).get(BlockSpaceProgram.PART_DATA);
        var nodes = new ArrayList<>(List.of(root, part(tank, new BlockPos(0, -1, 0), -1),
                part(engine, new BlockPos(0, -2, 0), 0)));
        var links = new ArrayList<>(List.of(surface(0, 1, Direction.DOWN, BOTTOM, TOP),
                surface(1, 2, Direction.DOWN, BOTTOM, TOP)));
        if (!baked) {
            var origin = new BlockPos(-1, 0, 0);
            nodes.add(ShipDesign.Node.hull(HullRegion.capture(Map.of(origin, core), origin), origin));
            var cut = new ShipDesign.CutFace(BlockPos.ZERO, Direction.WEST);
            links.add(new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.WEST, cut.center()),
                    new ShipDesign.Endpoint(3, -1, Direction.EAST, new Vec3(1, 0.5, 0.5)),
                    true, true, 1, List.of(cut)));
        }
        if (layout.equals("seat")) {
            var cabin = bake(Map.of(BlockPos.ZERO, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState()));
            nodes.add(part(cabin, new BlockPos(0, -1, 1), -1));
            links.add(surface(1, 4, Direction.SOUTH, new Vec3(0.5, 0.5, 1), new Vec3(0.5, 0.5, 0)));
        }
        var design = new ShipDesign(nodes, links, baked ? 1 : 2);
        if (!design.isValid()) {
            throw new IllegalStateException("Invalid probe trial layout");
        }
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.SHIP_DESIGN, design);
        var ship = AssembledShipEntity.spawn(level, blueprint, new Vec3(10, 200, 0), OctahedralGroup.IDENTITY, owner.getUUID());
        if (ship == null) {
            throw new IllegalStateException("Could not create the trial ship");
        }
        ship.setCustomName(Component.literal("Probe " + layout));
        return ship;
    }

    private static BakedPart bake(Map<BlockPos, BlockState> blocks) {
        return BakedPart.bake(blocks).orElseThrow();
    }

    private static ShipDesign.Node part(BakedPart part, BlockPos position, int engine) {
        return new ShipDesign.Node(part, new PartPose(position.multiply(4), OctahedralGroup.IDENTITY), engine);
    }

    private static ShipDesign.Link surface(int from, int to, Direction normal, Vec3 first, Vec3 second) {
        return new ShipDesign.Link(new ShipDesign.Endpoint(from, -1, normal, first),
                new ShipDesign.Endpoint(to, -1, normal.getOpposite(), second), true, false, -1);
    }
}
