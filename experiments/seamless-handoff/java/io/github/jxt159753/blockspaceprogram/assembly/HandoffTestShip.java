package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartTemplateRecipe;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class HandoffTestShip {
    private static final Vec3 BOTTOM = new Vec3(0.5, 0, 0.5);
    private static final Vec3 TOP = new Vec3(0.5, 1, 0.5);
    private static final int SIDE = 18;
    private static final int DECKS = 25;

    private HandoffTestShip() {}

    public static AssembledShipEntity spawn(ServerPlayer player, boolean large) {
        var level = player.serverLevel();
        var design = design(level, large);
        if (!design.isValid()) {
            throw new IllegalStateException("Handoff test layout is invalid");
        }
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.SHIP_DESIGN, design);
        Vec3 origin = new Vec3(10, 200, 0);
        var ship = AssembledShipEntity.spawn(level, blueprint, origin, OctahedralGroup.IDENTITY, player.getUUID());
        if (ship == null || !ship.activeFlight().board(player)) {
            throw new IllegalStateException("Could not board the handoff test ship");
        }
        return ship;
    }

    public static ShipDesign design(ServerLevel level, boolean large) {
        var pod = single(BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var tank = single(BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        var recipe = (PartTemplateRecipe) level.getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "small_engine")).orElseThrow().value();
        var engine = recipe.getResultItem(level.registryAccess()).get(BlockSpaceProgram.PART_DATA);
        return large ? large(pod, tank, engine) : small(pod, tank, engine);
    }

    private static ShipDesign small(BakedPart pod, BakedPart tank, BakedPart engine) {
        var nodes = List.of(part(pod, BlockPos.ZERO, -1), part(tank, new BlockPos(0, -1, 0), -1),
                part(engine, new BlockPos(0, -2, 0), 0));
        var links = List.of(surface(0, Direction.DOWN, BOTTOM, 1, TOP), surface(1, Direction.DOWN, BOTTOM, 2, TOP));
        return new ShipDesign(nodes, links, 1);
    }

    private static ShipDesign large(BakedPart pod, BakedPart tank, BakedPart engine) {
        var nodes = new ArrayList<ShipDesign.Node>();
        var links = new ArrayList<ShipDesign.Link>();
        for (int deck = 0; deck < DECKS; deck++) {
            var origin = new BlockPos(0, deck, 0);
            var blocks = new LinkedHashMap<BlockPos, BlockState>();
            for (int x = 0; x < SIDE; x++) {
                for (int z = 0; z < SIDE; z++) {
                    blocks.put(origin.offset(x, 0, z), (deck % 5 == 0 ? Blocks.GRAY_CONCRETE
                            : Blocks.WHITE_CONCRETE).defaultBlockState());
                }
            }
            addHull(nodes, blocks, origin);
            if (deck > 0) {
                var cut = new ArrayList<ShipDesign.CutFace>();
                for (int x = 0; x < SIDE; x++) {
                    for (int z = 0; z < SIDE; z++) {
                        cut.add(new ShipDesign.CutFace(new BlockPos(x, 0, z), Direction.UP));
                    }
                }
                links.add(cut(deck - 1, deck, cut));
            }
        }
        for (int side = 0; side < 2; side++) {
            int x = side == 0 ? 2 : SIDE - 3;
            var origin = new BlockPos(x, DECKS, 3);
            var panels = new LinkedHashMap<BlockPos, BlockState>();
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 11; z++) {
                    panels.put(origin.offset(0, y, z), BlockSpaceProgram.FAIRING_PANEL.get().defaultBlockState());
                }
            }
            addHull(nodes, panels, origin);
            var faces = new ArrayList<ShipDesign.CutFace>();
            for (int z = 3; z < 14; z++) {
                faces.add(new ShipDesign.CutFace(new BlockPos(x, 0, z), Direction.UP));
            }
            var first = new ShipDesign.Endpoint(DECKS - 1, -1, Direction.UP, faces.getFirst().center());
            var second = new ShipDesign.Endpoint(DECKS + side, -1, Direction.DOWN, BOTTOM);
            links.add(new ShipDesign.Link(first, second, true, true, 1, faces));
        }
        attach(nodes, links, pod, new BlockPos(8, DECKS, 8), DECKS - 1, Direction.UP, -1);
        attach(nodes, links, tank, new BlockPos(8, -1, 8), 0, Direction.DOWN, -1);
        attach(nodes, links, engine, new BlockPos(9, -1, 8), 0, Direction.DOWN, 0);
        var tile = single(Blocks.ORANGE_CONCRETE.defaultBlockState());
        var rcs = single(BlockSpaceProgram.RCS_QUAD.get().defaultBlockState());
        for (int i = 0; i < 33; i++) {
            attach(nodes, links, i == 0 ? rcs : tile, new BlockPos(i % 6 + 2, -1, i / 6 + 2), 0, Direction.DOWN, -1);
        }
        return new ShipDesign(nodes, links, 2);
    }

    private static ShipDesign.Link cut(int lower, int upper, List<ShipDesign.CutFace> faces) {
        return new ShipDesign.Link(new ShipDesign.Endpoint(lower, -1, Direction.UP, faces.getFirst().center()),
                new ShipDesign.Endpoint(upper, -1, Direction.DOWN, BOTTOM), true, true, 1, faces);
    }

    private static void addHull(List<ShipDesign.Node> nodes, Map<BlockPos, BlockState> blocks, BlockPos origin) {
        nodes.add(ShipDesign.Node.hull(HullRegion.capture(blocks, origin), origin));
    }

    private static void attach(List<ShipDesign.Node> nodes, List<ShipDesign.Link> links, BakedPart part, BlockPos position,
            int hull, Direction normal, int stage) {
        int index = nodes.size();
        nodes.add(part(part, position, stage));
        Vec3 anchor = normal == Direction.UP ? BOTTOM : TOP;
        Vec3 offset = Vec3.atLowerCornerOf(position).subtract(nodes.get(hull).pose().position());
        links.add(surface(hull, normal, offset.add(anchor), index, anchor));
    }

    private static ShipDesign.Link surface(int from, Direction normal, Vec3 anchor, int to, Vec3 otherAnchor) {
        return new ShipDesign.Link(new ShipDesign.Endpoint(from, -1, normal, anchor),
                new ShipDesign.Endpoint(to, -1, normal.getOpposite(), otherAnchor), true, false, -1);
    }

    private static ShipDesign.Node part(BakedPart part, BlockPos position, int engine) {
        return new ShipDesign.Node(part, new PartPose(position.multiply(4), OctahedralGroup.IDENTITY), engine);
    }

    private static BakedPart single(BlockState state) {
        return BakedPart.bake(Map.of(BlockPos.ZERO, state)).orElseThrow();
    }
}
