package io.github.jxt159753.blockspaceprogram.assembly;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankTrial;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class SmoothTankFixtures {
    private static final List<String> FIXTURES = List.of("column", "odd", "even", "cut", "invalid", "transition", "stripes", "rocket");

    private SmoothTankFixtures() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var fixtures = literal("fixture");
        for (var name : FIXTURES) {
            fixtures.then(literal(name).executes(context -> fixture(context.getSource(), name)));
        }

        event.getDispatcher().register(literal("bsp_smooth_tanks").requires(source -> source.hasPermission(2))
                .then(fixtures)
                .then(literal("inspect").executes(context -> inspect(context.getSource())))
                .then(literal("states").executes(context -> states(context.getSource())))
                .then(literal("columns").then(argument("count", IntegerArgumentType.integer(1, 20))
                        .executes(context -> columns(context.getSource(), IntegerArgumentType.getInteger(context, "count"))))));
    }

    private static int states(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatableWithFallback("smooth_tanks.blockspaceprogram.states",
                "Block states: fuel tank %s, separator tank %s, shroud %s, fairing panel %s",
                BlockSpaceProgram.FUEL_TANK.get().getStateDefinition().getPossibleStates().size(),
                BlockSpaceProgram.SEPARATOR_TANK.get().getStateDefinition().getPossibleStates().size(),
                BlockSpaceProgram.INTERSTAGE_SHROUD.get().getStateDefinition().getPossibleStates().size(),
                BlockSpaceProgram.FAIRING_PANEL.get().getStateDefinition().getPossibleStates().size()), false);
        return 1;
    }

    private static int fixture(CommandSourceStack source, String name) {
        var base = BlockPos.containing(source.getPosition());
        var level = source.getLevel();
        int top = switch (name) {
            case "column" -> square(level, base, 3, 6, DyeColor.LIGHT_GRAY);
            case "odd" -> {
                square(level, base, 5, 2, DyeColor.LIGHT_GRAY);
                square(level, base.above(2), 3, 2, DyeColor.ORANGE);
                yield 4 + square(level, base.above(4), 1, 2, DyeColor.CYAN);
            }
            case "even" -> {
                square(level, base, 4, 2, DyeColor.LIGHT_GRAY);
                yield 2 + square(level, base.above(2), 2, 2, DyeColor.CYAN);
            }
            case "cut" -> {
                square(level, base, 3, 3, DyeColor.ORANGE);
                square(level, base.above(3), 3, 3, DyeColor.CYAN);
                var separator = BlockSpaceProgram.SEPARATOR_TANK.get().defaultBlockState()
                        .setValue(FuelTankBlock.SMOOTH_SHAPE, Shape.SMOOTH).setValue(FuelTankBlock.COLOR, DyeColor.ORANGE);
                level.setBlock(base.above(2), separator, Block.UPDATE_ALL);
                yield 6;
            }
            case "invalid" -> {
                square(level, base, 3, 2, DyeColor.CYAN);
                layer(level, base.above(2).offset(-1, 0, -1), 3, 4, DyeColor.ORANGE);
                yield 3 + square(level, base.above(3), 3, 3, DyeColor.LIGHT_GRAY);
            }
            case "transition" -> {
                square(level, base, 5, 2, DyeColor.LIGHT_GRAY);
                yield 2 + square(level, base.above(2), 3, 3, DyeColor.ORANGE);
            }
            case "stripes" -> {
                square(level, base, 3, 2, DyeColor.RED);
                square(level, base.above(2), 3, 2, DyeColor.WHITE);
                yield 4 + square(level, base.above(4), 3, 2, DyeColor.BLUE);
            }
            case "rocket" -> {
                level.setBlockAndUpdate(base, BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
                level.setBlockAndUpdate(base.above(), BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState());
                for (int i = 2; i < 6; i++) {
                    level.setBlockAndUpdate(base.above(i), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
                }
                level.setBlockAndUpdate(base.above(6), Blocks.OAK_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(base.above(7), BlockSpaceProgram.PARACHUTE.get().defaultBlockState());
                yield 8;
            }
            default -> throw new IllegalArgumentException(name);
        };
        var seat = base.above(top);
        level.setBlockAndUpdate(seat, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        source.sendSuccess(() -> Component.translatableWithFallback("smooth_tanks.blockspaceprogram.fixture",
                "Fixture seat at %s", seat.toShortString()), false);
        return 1;
    }

    private static int square(ServerLevel level, BlockPos center, int size, int height, DyeColor color) {
        int offset = (size - 1) / 2;
        for (int row = 0; row < height; row++) {
            layer(level, center.offset(-offset, row, -offset), size, size, color);
        }
        return height;
    }

    private static void layer(ServerLevel level, BlockPos corner, int width, int length, DyeColor color) {
        var tank = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState()
                .setValue(FuelTankBlock.SMOOTH_SHAPE, Shape.SMOOTH).setValue(FuelTankBlock.COLOR, color);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < length; z++) {
                level.setBlock(corner.offset(x, 0, z), tank, Block.UPDATE_ALL);
            }
        }
    }

    private static int columns(CommandSourceStack source, int count) {
        var base = BlockPos.containing(source.getPosition());
        for (int i = 0; i < count; i++) {
            square(source.getLevel(), base.offset((i % 5) * 6, 0, (i / 5) * 6), 3, 16, DyeColor.LIGHT_GRAY);
        }
        source.sendSuccess(() -> Component.translatableWithFallback("smooth_tanks.blockspaceprogram.columns",
                "Built %s world-rendering benchmark columns", count), false);
        return count;
    }

    private static int inspect(CommandSourceStack source) {
        var pos = BlockPos.containing(source.getPosition());
        var result = HullAssembly.inspect(new HullAssembly.Target(source.getLevel(), pos, Vec3.atCenterOf(pos)));
        if (result.error() != null) {
            source.sendFailure(result.error());
            return 0;
        }
        var design = result.snapshot().design();
        var stages = StagePerformance.calculate(design);
        var stage = stages.getFirst();
        String readings = String.format(Locale.ROOT, "%.3f / %.3f kg, TWR %.4f, Δv %.4f m/s",
                design.fullMass(), design.fuelCapacity(), stage.thrustToWeight(), stage.deltaV());
        source.sendSuccess(() -> Component.translatableWithFallback("smooth_tanks.blockspaceprogram.inspect",
                "Hull nodes: %s, separations: %s. Wet mass / fuel: %s",
                design.nodes().size(), design.links().stream().filter(ShipDesign.Link::separable).count(), readings), false);
        for (var entry : SmoothTankHulls.shells(design)) {
            var shell = entry.shell();
            var rings = shell.profile(SmoothTankTrial.TRANSITION).rings();
            source.sendSuccess(() -> Component.translatableWithFallback("smooth_tanks.blockspaceprogram.profile",
                "Node %s, axis (%s, %s), base Y %s, %s rings: %s",
                    entry.node() + 1, shell.axis().x(), shell.axis().z(), shell.baseY(), rings.size(), rings.toString()), false);
        }
        return 1;
    }
}
