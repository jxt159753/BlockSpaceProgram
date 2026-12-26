package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.BlockSpaceProgram.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import com.mojang.math.OctahedralGroup;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Real hulls on the #393 test pad. Computer identity is intentionally absent from blueprints. */
public final class ComputerFixture {
    public static final BlockPos PAD = new BlockPos(0, 150, 0);
    public static final TagKey<Block> COMPUTERS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "ship_computers"));

    private ComputerFixture() {}

    public static boolean placePad(ServerLevel level) {
        if (level.getBlockState(PAD).is(LAUNCH_PAD.get())) {
            return false;
        }
        var template = level.getStructureManager().get(ResourceLocation.parse("bsp_ascent_hitches:small_powered_pad"))
                .orElseThrow();
        var start = PAD.offset(-2, 0, -2);
        for (var cell : BlockPos.betweenClosed(start, start.offset(4, 1, 4))) {
            if (!level.isEmptyBlock(cell)) throw new IllegalStateException("Test pad obstructed at " + cell);
        }
        // The old chests contain pre-#480 baked parts and cannot be decoded on this build.
        var settings = new StructurePlaceSettings().addProcessor(new BlockIgnoreProcessor(
                java.util.List.of(Blocks.CHEST, Blocks.BARREL)));
        template.placeInWorld(level, start, start, settings, level.random, Block.UPDATE_ALL);
        if (!level.getBlockState(PAD).is(LAUNCH_PAD.get())) {
            throw new IllegalStateException("Missing launch pad");
        }
        return true;
    }

    private static BlockState computer(boolean advanced) {
        String id = advanced ? "computer_advanced" : "computer_normal";
        var computer = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("computercraft", id));
        if (!computer.defaultBlockState().is(COMPUTERS)) throw new IllegalStateException(id);
        return computer.defaultBlockState();
    }

    private static ShipDesign build(Map<BlockPos, BlockState> blocks, BlockPos seat) {
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(seat),
                HullAssembly.AttachedParts.EMPTY, Map.of(), 128, 10, true, true, (marker, shell, cells, blocked) -> {});
        if (layout.error() != null) {
            throw new IllegalStateException(layout.error().toString());
        }
        return layout.design();
    }

    private static int stage(Map<BlockPos, BlockState> blocks, BlockPos bottom, int tanks) {
        blocks.put(bottom, NOZZLE_SEGMENT.get().defaultBlockState());
        blocks.put(bottom.above(), COMBUSTION_CHAMBER.get().defaultBlockState());
        for (int i = 0; i < tanks; i++) {
            blocks.put(bottom.above(2 + i), FUEL_TANK.get().defaultBlockState());
        }
        return 2 + tanks;
    }

    public static ShipDesign rocket(boolean parallel) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var base = BlockPos.ZERO;
        if (parallel) {
            for (Direction side : new Direction[] {Direction.EAST, Direction.WEST}) {
                var booster = base.relative(side, 2);
                int height = stage(blocks, booster, 1);
                blocks.put(booster.above(height).relative(side.getOpposite()),
                        SEPARATION_INTERFACE.get().defaultBlockState().setValue(FACING, side.getOpposite()));
                blocks.put(booster.above(height), PROBE_CORE.get().defaultBlockState());
            }
        } else {
            int bottom = stage(blocks, base, 2);
            blocks.put(base.above(bottom), SEPARATION_INTERFACE.get().defaultBlockState());
            base = base.above(bottom + 1);
        }
        var top = base.above(stage(blocks, base, 4));
        blocks.put(top, PARACHUTE.get().defaultBlockState());
        blocks.put(top.above(), computer(parallel));
        blocks.put(top.above(2), COMMAND_SEAT.get().defaultBlockState());
        var design = build(blocks, top.above(2));
        if (parallel) {
            var nodes = design.nodes().stream().map(node -> node.engineStage() < 0 ? node
                    : node.withStages(0, node.parachuteStage())).toList();
            design = new ShipDesign(nodes, design.links(), design.stageCount());
        }
        return design;
    }

    public static AssembledShipEntity launch(ServerPlayer player, ShipDesign design) {
        var level = player.serverLevel();
        var stack = new ItemStack(SHIP_BLUEPRINT.get());
        stack.set(SHIP_DESIGN, design);
        var previous = SableShipFlight.activeShips(level);
        var hit = new BlockHitResult(Vec3.atCenterOf(PAD), Direction.UP, PAD, false);
        var pad = (LaunchPadBlock) level.getBlockState(PAD).getBlock();
        var result = pad.useItemOn(stack, level.getBlockState(PAD), level, PAD, player, InteractionHand.MAIN_HAND, hit);
        return SableShipFlight.activeShips(level).stream().filter(ship -> !previous.contains(ship))
                .findFirst().orElseThrow(() -> new IllegalStateException("Launch rejected: " + result));
    }

    public static ShipDesign chaser() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var bottom = BlockPos.ZERO;
        blocks.put(bottom, DOCKING_INTERFACE.get().defaultBlockState().setValue(FACING, Direction.DOWN));
        blocks.put(bottom.above(), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(bottom.above(2), FUEL_TANK.get().defaultBlockState());
        blocks.put(bottom.above(3), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(bottom.above(4), computer(true));
        blocks.put(bottom.above(5), COMMAND_SEAT.get().defaultBlockState());
        for (var side : Direction.Plane.HORIZONTAL) {
            blocks.put(bottom.above(2).relative(side), RCS_QUAD.get().defaultBlockState().setValue(FACING, side));
        }
        return build(blocks, bottom.above(5));
    }

    public static AssembledShipEntity target(ServerLevel level) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(BlockPos.ZERO, COMMAND_SEAT.get().defaultBlockState());
        blocks.put(BlockPos.ZERO.above(), DOCKING_INTERFACE.get().defaultBlockState());
        var stack = new ItemStack(SHIP_BLUEPRINT.get());
        stack.set(FLIGHT_LAYOUT, build(blocks, BlockPos.ZERO));
        return AssembledShipEntity.spawn(level, stack, new Vec3(6, 157, 6), OctahedralGroup.IDENTITY, null);
    }

    public static BlockPos computerPosition(AssembledShipEntity ship) {
        var result = new BlockPos.MutableBlockPos();
        for (var node : ship.design().nodes()) {
            if (node.hull() != null) {
                node.hull().forEachBlock((cell, state) -> {
                    if (state.is(COMPUTERS)) result.set(cell.offset(node.hullOrigin()).offset(ship.blockPosition()));
                });
            }
        }
        if (!ship.level().getBlockState(result).is(COMPUTERS)) {
            throw new IllegalStateException("Missing computer in Sable plot at " + result);
        }
        return result.immutable();
    }
}
