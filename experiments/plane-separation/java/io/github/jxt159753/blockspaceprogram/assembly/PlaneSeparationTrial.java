package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class PlaneSeparationTrial {
    private PlaneSeparationTrial() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("bsp_plane_separation").requires(source -> source.hasPermission(2));
        for (var fixture : List.of("plane", "moat", "bay", "bypass", "booster", "crossing", "legacy", "profiles", "caps")) {
            root.then(Commands.literal(fixture).executes(context -> place(context.getSource(), fixture)));
        }
        event.getDispatcher().register(root);
    }

    private static int place(CommandSourceStack source, String fixture) {
        var origin = BlockPos.containing(source.getPosition());
        var structure = fixture(fixture);
        var level = source.getLevel();
        if (structure.keySet().stream().map(origin::offset).anyMatch(pos -> !level.getBlockState(pos).isAir())) {
            source.sendFailure(Component.translatable("assembly.blockspaceprogram.plane_fixture_requires_air"));
            return 0;
        }
        PlaneSeparationBlocks.segmentStates(structure).forEach((pos, state) ->
                level.setBlock(origin.offset(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        source.sendSuccess(() -> Component.translatable("assembly.blockspaceprogram.plane_fixture_placed", fixture,
                origin.toShortString()), false);
        return 1;
    }

    private static Map<BlockPos, BlockState> fixture(String name) {
        var marker = BlockSpaceProgram.SEPARATION_INTERFACE.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        var tank = PlaneSeparationBlocks.FUEL_TANK.get().defaultBlockState();
        var separator = PlaneSeparationBlocks.SEPARATOR_TANK.get().defaultBlockState();
        var shroud = PlaneSeparationBlocks.SHROUD.get().defaultBlockState();
        var nozzle = BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        var chamber = BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        var seat = BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState();
        var blocks = switch (name) {
            case "plane", "moat", "legacy" -> PlaneSeparationFixtures.plane(marker, name.equals("moat"), name.equals("legacy"));
            case "bay", "bypass" -> PlaneSeparationFixtures.engineBay(3, tank, shroud, name.equals("bay") ? marker : nozzle,
                    nozzle, chamber, DyeColor.ORANGE);
            case "booster", "crossing" -> PlaneSeparationFixtures.boosters(tank,
                    separator.setValue(BlockStateProperties.FACING, Direction.EAST), name.equals("crossing") ? marker : null);
            case "caps" -> PlaneSeparationFixtures.boosters(tank, tank,
                    separator.setValue(BlockStateProperties.FACING, Direction.UP));
            case "profiles" -> profiles(tank, shroud, marker, nozzle, chamber);
            default -> throw new IllegalArgumentException(name);
        };
        int seatHeight = switch (name) {
            case "plane", "moat", "legacy" -> 2;
            case "bay", "bypass" -> 7;
            case "booster", "crossing", "caps" -> 4;
            default -> -1;
        };
        if (seatHeight >= 0) {
            blocks.put(BlockPos.ZERO.above(seatHeight), seat);
        }
        return blocks;
    }

    private static Map<BlockPos, BlockState> profiles(BlockState tank, BlockState shroud, BlockState marker, BlockState nozzle,
            BlockState chamber) {
        var profiles = new LinkedHashMap<BlockPos, BlockState>();
        for (int size : new int[]{2, 3, 5}) {
            DyeColor color = switch (size) {
                case 2 -> DyeColor.LIGHT_GRAY;
                case 3 -> DyeColor.ORANGE;
                default -> DyeColor.LIGHT_BLUE;
            };
            int x = (size - 2) * 5;
            var tower = PlaneSeparationFixtures.engineBay(size, tank, shroud, marker, nozzle, chamber, color);
            tower.forEach((pos, state) -> profiles.put(pos.offset(x, 0, 0), state));
        }
        // A second 2 x 2 profile leaves the interior visible from above.
        var open = PlaneSeparationFixtures.engineBay(2, tank, shroud, marker, nozzle, chamber, DyeColor.LIGHT_GRAY);
        open.forEach((pos, state) -> {
            if (pos.getY() < 6) {
                profiles.put(pos.offset(0, 0, 6), state);
            }
        });
        return profiles;
    }
}
