package io.github.jxt159753.blockspaceprogram.assembly;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class NoseConeFixtures {
    private static final String PREFIX = "nose_cones.blockspaceprogram.";
    private static final List<String> CASES =
            List.of("rectangle", "off_center", "multiple", "boosters", "blocked", "baked");

    private NoseConeFixtures() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var fixtures = literal("fixture");
        for (var name : CASES) {
            fixtures.then(literal(name).executes(context -> fixture(context.getSource(), name)));
        }
        var root = literal("bsp_nose_cones").requires(source -> source.hasPermission(2));
        root.then(fixtures);
        root.then(literal("column").then(argument("size", IntegerArgumentType.integer(1, 5))
                .then(argument("shape", StringArgumentType.word())
                        .then(argument("style", StringArgumentType.word())
                                .then(argument("color", StringArgumentType.word())
                                        .executes(context -> column(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "size"),
                                                StringArgumentType.getString(context, "shape"),
                                                StringArgumentType.getString(context, "style"),
                                                StringArgumentType.getString(context, "color"))))))));
        root.then(literal("field").then(argument("count", IntegerArgumentType.integer(1, 40))
                .executes(context -> field(context.getSource(), IntegerArgumentType.getInteger(context, "count")))));
        root.then(literal("rocket").then(argument("size", IntegerArgumentType.integer(1, 3))
                .then(argument("style", StringArgumentType.word()).executes(context -> rocket(context.getSource(),
                        IntegerArgumentType.getInteger(context, "size"), StringArgumentType.getString(context, "style"))))));
        root.then(literal("widen").executes(context -> {
            var source = context.getSource();
            var seat = BlockPos.containing(source.getPosition());
            layer(source.getLevel(), seat.above(), 5, 5, tank(Shape.ROUNDED));
            layer(source.getLevel(), seat.above(2), 5, 5, tank(Shape.ROUNDED));
            return seats(source, seat);
        }));
        root.then(literal("inspect").executes(context -> inspect(context.getSource(), false, false)));
        root.then(literal("preview").executes(context -> inspect(context.getSource(), true, false)));
        root.then(literal("blueprint").executes(context -> inspect(context.getSource(), false, true)));
        event.getDispatcher().register(root);
    }

    private static int column(CommandSourceStack source, int size, String shapeId, String styleId, String colorId) {
        var style = style(styleId);
        var color = DyeColor.byName(colorId, null);
        var shape = Arrays.stream(Shape.values()).filter(value -> value.getSerializedName().equals(shapeId))
                .findFirst().orElse(null);
        if (shape == null || color == null || style == null) {
            return 0;
        }
        var seat = BlockPos.containing(source.getPosition());
        column(source.getLevel(), seat, size, shape, style, color);
        return seats(source, seat);
    }

    private static void column(ServerLevel level, BlockPos seat, int size, Shape shape, Style style, DyeColor color) {
        level.setBlockAndUpdate(seat, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        var tank = tank(shape);
        layer(level, seat.above(), size, size, tank);
        layer(level, seat.above(2), size, size, tank);
        marker(level, seat.above(3), style, color);
    }

    private static int fixture(CommandSourceStack source, String name) {
        var level = source.getLevel();
        var seat = BlockPos.containing(source.getPosition());
        var top = seat.above(2);
        var tank = tank(Shape.ROUNDED);
        int size = name.equals("blocked") || name.equals("baked") ? 5 : 3;
        column(level, seat, size, Shape.ROUNDED, Style.OGIVE, DyeColor.WHITE);
        switch (name) {
            case "rectangle" -> layer(level, top, 3, 4, tank);
            case "off_center" -> {
                level.setBlockAndUpdate(top.above(), Blocks.AIR.defaultBlockState());
                marker(level, top.above().east(), Style.OGIVE, DyeColor.WHITE);
            }
            case "multiple" -> marker(level, top.above().east(), Style.OGIVE, DyeColor.RED);
            case "boosters" -> {
                for (var side : List.of(Direction.WEST, Direction.EAST)) {
                    var booster = top.relative(side, 2);
                    var separator = BlockSpaceProgram.SEPARATOR_TANK.get().defaultBlockState()
                            .setValue(BlockStateProperties.FACING, side.getOpposite())
                            .setValue(FuelTankBlock.SHAPE, Shape.ROUNDED);
                    level.setBlockAndUpdate(booster.below(), separator);
                    level.setBlockAndUpdate(booster, tank);
                    marker(level, booster.above(), Style.OGIVE, DyeColor.LIGHT_BLUE);
                }
            }
            case "blocked" -> level.setBlockAndUpdate(top.above(2), Blocks.IRON_BLOCK.defaultBlockState());
            case "baked" -> {
                var part = BakedPart.bake(Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState())).orElseThrow();
                var stack = new ItemStack(BlockSpaceProgram.BAKED_PART.get());
                stack.set(BlockSpaceProgram.PART_DATA, part);
                var entity = PlacedPartEntity.create(level, stack, Vec3.atLowerCornerOf(top.above(3)),
                        OctahedralGroup.IDENTITY);
                level.addFreshEntity(entity);
            }
            default -> throw new IllegalArgumentException(name);
        }
        return seats(source, seat);
    }

    private static int field(CommandSourceStack source, int count) {
        var origin = BlockPos.containing(source.getPosition());
        for (int i = 0; i < count; i++) {
            column(source.getLevel(), origin.offset((i % 8) * 8, 0, (i / 8) * 8),
                    5, Shape.ROUNDED, Style.OGIVE, DyeColor.WHITE);
        }
        source.sendSuccess(() -> Component.translatable(PREFIX + "built", count), false);
        return count;
    }

    private static int rocket(CommandSourceStack source, int size, String styleId) {
        var style = style(styleId);
        if (size != 1 && size != 3 || style == null && !styleId.equals("none")) {
            return 0;
        }
        var base = BlockPos.containing(source.getPosition());
        var level = source.getLevel();
        var nozzle = BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState();
        var chamber = BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState();
        layer(level, base, size, size, nozzle);
        layer(level, base.above(), size, size, chamber);
        for (int y = 2; y < 6; y++) {
            layer(level, base.above(y), size, size, tank(Shape.SQUARE));
        }
        var seat = base.above(8);
        if (size == 1) {
            level.setBlockAndUpdate(base.above(6), Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(base.above(7), BlockSpaceProgram.PARACHUTE.get().defaultBlockState());
            level.setBlockAndUpdate(seat, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
            if (style != null) {
                marker(level, seat.above(), style, DyeColor.WHITE);
            }
        } else {
            seat = base.above(2);
            level.setBlockAndUpdate(seat, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
            if (style != null) {
                marker(level, base.above(6), style, DyeColor.WHITE);
            }
        }
        return seats(source, seat);
    }

    private static int inspect(CommandSourceStack source, boolean preview, boolean blueprint) {
        var pos = BlockPos.containing(source.getPosition());
        var target = new HullAssembly.Target(source.getLevel(), pos, Vec3.atCenterOf(pos));
        var inspection = HullAssembly.inspect(target);
        if (inspection.error() != null) {
            source.sendFailure(inspection.error());
        }
        var snapshot = inspection.snapshot();
        if (snapshot == null) {
            return 0;
        }
        var design = snapshot.design();
        var fits = NoseConeAssembly.fit(snapshot.blocks());
        for (var node : design.nodes()) {
            if (!NoseConeAssembly.isNose(node)) {
                continue;
            }
            var position = node.pose().position().add(Vec3.atLowerCornerOf(pos));
            var fit = fits.stream().filter(candidate -> candidate.axis().distanceToSqr(position) < 1e-12).findFirst();
            var shell = node.shell();
            source.sendSuccess(() -> Component.translatable(PREFIX + "inspection",
                    shell.nose().orElseThrow().style().getSerializedName(), fit.map(f -> f.marker().toShortString()).orElse(""),
                    decimal(shell.profile().radius() * 2), decimal(shell.profile().height()), position.toString(),
                    decimal(shell.mass()), decimal(shell.dragCoefficient()), NoseConeAssembly.cells(node).size(),
                    fit.map(f -> f.fit().issue().name()).orElse("")), false);
        }
        if (snapshot.noseWarning() != null) {
            source.sendSuccess(snapshot::noseWarning, false);
        }
        var planet = PlanetFlightProperties.in(source.getLevel());
        double density = planet == null ? 1.225 : planet.seaLevelDensity();
        double drag = ShipAerodynamics.project(design, index -> false)
                .dragForce(new Vector3d(0, 1, 0), density, 200, Double.POSITIVE_INFINITY);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), -1);
        source.sendSuccess(() -> Component.translatable(PREFIX + "flight", decimal(drag), state.cells().size()), false);
        var player = source.getPlayer();
        if (preview && player != null && target.canUse(player)) {
            AssemblyMenu.openHull(player, target, snapshot, inspection.error());
        } else if (blueprint && player != null && inspection.error() == null) {
            var stack = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
            stack.set(BlockSpaceProgram.SHIP_DESIGN, design);
            if (!player.addItem(stack)) {
                player.drop(stack, false);
            }
            source.sendSuccess(() -> Component.translatable(PREFIX + "blueprint"), false);
        }
        return 1;
    }

    private static String decimal(double number) {
        return String.format(Locale.ROOT, "%.4f", number);
    }

    private static int seats(CommandSourceStack source, BlockPos pos) {
        source.sendSuccess(() -> Component.translatable(PREFIX + "fixture", pos.toShortString()), false);
        return 1;
    }

    @Nullable
    private static Style style(String id) {
        return Arrays.stream(Style.values()).filter(value -> value.getSerializedName().equals(id)).findFirst().orElse(null);
    }

    private static BlockState tank(Shape shape) {
        return BlockSpaceProgram.FUEL_TANK.get().defaultBlockState().setValue(FuelTankBlock.SHAPE, shape);
    }

    private static void layer(ServerLevel level, BlockPos center, int width, int depth, BlockState state) {
        var corner = center.offset(-(width - 1) / 2, 0, -(depth - 1) / 2);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                level.setBlockAndUpdate(corner.offset(x, 0, z), state);
            }
        }
    }

    private static void marker(ServerLevel level, BlockPos at, Style style, DyeColor color) {
        level.setBlockAndUpdate(at, BlockSpaceProgram.NOSE_CONE.get().defaultBlockState()
                .setValue(NoseConeBlock.STYLE, style).setValue(NoseConeBlock.COLOR, color));
    }
}
