package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ProceduralShellTrials {
    private static final String TAG = "bsp_shell_trial";

    private ProceduralShellTrials() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        var root = Commands.literal("bsp_shells").requires(source -> source.hasPermission(2));
        var spawn = Commands.literal("fixture");
        for (var name : List.of("bay", "narrow", "quad", "booster", "payload", "wide", "offset", "panels", "tank", "combined")) {
            spawn.then(Commands.literal(name).executes(context -> place(context.getSource(), name)));
        }
        root.then(spawn)
                .then(Commands.literal("inspect").executes(context -> inspect(context.getSource(), "inspect")))
                .then(Commands.literal("preview").executes(context -> inspect(context.getSource(), "preview")))
                .then(Commands.literal("spawn").executes(context -> inspect(context.getSource(), "spawn")))
                .then(Commands.literal("skirts").then(Commands.argument("mode", StringArgumentType.word())
                        .executes(context -> {
                            try {
                                ProceduralShells.skirts = ProceduralShells.Skirts.valueOf(
                                        StringArgumentType.getString(context, "mode").toUpperCase(Locale.ROOT));
                            } catch (IllegalArgumentException invalid) {
                                return report(context.getSource(), "Expected strict, fit or off", 0);
                            }
                            return report(context.getSource(), ProceduralShells.skirts.name(), 1);
                        })))
                .then(Commands.literal("seam").then(Commands.literal("x").executes(context -> {
                    ProceduralShells.seam = 0;
                    return report(context.getSource(), "X", 1);
                })).then(Commands.literal("z").executes(context -> {
                    ProceduralShells.seam = 1;
                    return report(context.getSource(), "Z", 1);
                })))
                .then(Commands.literal("fragments").then(Commands.literal("visual").executes(context -> {
                    ProceduralShells.collidingFragments = false;
                    return report(context.getSource(), "visual", 1);
                })).then(Commands.literal("collision").executes(context -> {
                    ProceduralShells.collidingFragments = true;
                    return report(context.getSource(), "collision", 1);
                })))
                .then(Commands.literal("stage").executes(context -> withSable(context.getSource(), "stage")))
                .then(Commands.literal("state").executes(context -> withSable(context.getSource(), "state")));
        event.getDispatcher().register(root);
    }

    private static int place(CommandSourceStack source, String name) {
        var origin = BlockPos.containing(source.getPosition());
        var blocks = fixture(name);
        var level = source.getLevel();
        if (blocks.keySet().stream().map(origin::offset)
                .anyMatch(pos -> !level.isInWorldBounds(pos) || !level.getBlockState(pos).isAir())) {
            return report(source, "Fixture needs an empty volume", 0);
        }
        blocks.forEach((pos, state) -> level.setBlock(origin.offset(pos), state, Block.UPDATE_ALL));
        var seat = blocks.entrySet().stream().filter(entry -> entry.getValue().is(BlockSpaceProgram.COMMAND_SEAT.get()))
                .findFirst().orElseThrow().getKey();
        return report(source, "Seat at " + origin.offset(seat).toShortString(), 1);
    }

    private static int inspect(CommandSourceStack source, String action) {
        var level = source.getLevel();
        var start = BlockPos.containing(source.getPosition());
        var target = new HullAssembly.Target(level, start, Vec3.atCenterOf(start));
        var result = HullAssembly.inspect(target);
        if (result.error() != null || result.snapshot() == null) {
            source.sendFailure(result.error() == null
                    ? Component.translatable("procedural_shells.blockspaceprogram.inspect_failed") : result.error());
            return 0;
        }
        var design = result.snapshot().design();
        if (action.equals("preview")) {
            if (source.getPlayer() == null) {
                return report(source, "Preview requires a player", 0);
            }
            AssemblyMenu.openHull(source.getPlayer(), target, result.snapshot(), null);
        } else if (action.equals("spawn")) {
            var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
            blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT, design);
            var ship = AssembledShipEntity.spawn(level, blueprint, Vec3.atLowerCornerOf(start.above(80)),
                    OctahedralGroup.IDENTITY, null);
            if (ship == null) {
                return report(source, "Ship spawn failed", 0);
            }
            ship.addTag(TAG);
            report(source, "Ship " + ship.getUUID(), 1);
        }
        return report(source, describe(level, design), 1);
    }

    private static int withSable(CommandSourceStack source, String action) {
        if (!ModList.get().isLoaded("sable")) {
            return report(source, "Sable is required for this measurement", 0);
        }
        return ProceduralSableMeasurements.run(source, TAG, action);
    }

    static int report(CommandSourceStack source, String result, int success) {
        source.sendSuccess(() -> Component.translatable("procedural_shells.blockspaceprogram.report", result), false);
        return success;
    }

    static String describe(ServerLevel level, ShipDesign design) {
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = ShipDesign.FLIGHT_CODEC.encodeStart(ops, design).getOrThrow();
        boolean roundTrip = ShipDesign.FLIGHT_CODEC.parse(ops, saved).getOrThrow().equals(design);
        var projection = ShipAerodynamics.project(design, index -> false);
        var payload = Arrays.stream(AeroProjection.Side.values())
                .map(side -> projection.exposedArea(side, 0)).toList();
        var covers = new java.util.ArrayList<String>();
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            var shape = node.part() == null ? null : node.part().procedural().orElse(null);
            if (shape != null) {
                var vertices = shape.profile().mesh(shape.start(), shape.span(), !shape.isCover()).size() * 4;
                covers.add(String.format(Locale.ROOT, "%s#%d q=%d rings=%s mass=%.3f volume=%.3f vertices=%d exposed=%s",
                        shape.kind(), index, shape.quadrant(), shape.profile().rings(), node.dryMass(), shape.profile().volume(),
                        vertices, areas(projection, index)));
            }
        }
        var groups = HullFairings.groups(design);
        var open = ShipAerodynamics.project(design, index ->
                ProceduralShells.isFairing(design.nodes().get(index)) || groups.stream()
                        .anyMatch(group -> group.nodes().contains(index)));
        var engines = design.nodes().stream().map(node -> node.engines().size()).toList();
        return String.format(Locale.ROOT,
                "nodes=%d engines=%s stages=%d bytes=%d codec=%s dry=%.3f wet=%.3f payload=%s open=%s shapes=%s",
                design.nodes().size(), engines, design.stageCount(), design.flightLayoutBytes(level.registryAccess()),
                roundTrip, design.dryMass(), design.fullMass(), payload, areas(open, 0), covers);
    }

    private static List<Double> areas(AeroProjection projection, int node) {
        return Arrays.stream(AeroProjection.Side.values()).map(side -> projection.exposedArea(side, node)).toList();
    }

    private static Map<BlockPos, BlockState> fixture(String name) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var tank = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState();
        var seat = BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState();
        var nozzle = pointing(BlockSpaceProgram.NOZZLE_SEGMENT.get(), Direction.DOWN);
        var chamber = pointing(BlockSpaceProgram.COMBUSTION_CHAMBER.get(), Direction.DOWN);
        if (name.equals("booster")) {
            for (int y = 0; y < 4; y++) {
                for (int x = -2; x <= 2; x++) {
                    for (int z = -1; z <= 1; z++) {
                        blocks.put(new BlockPos(x, y, z), tank);
                    }
                }
            }
            blocks.put(BlockPos.ZERO, pointing(BlockSpaceProgram.SEPARATOR_TANK.get(), Direction.EAST));
            blocks.put(new BlockPos(2, 4, 0), seat);
        } else if (name.equals("tank")) {
            square(blocks, 3, 0, tank);
            blocks.put(new BlockPos(1, -1, 0), seat);
        } else if (List.of("bay", "narrow", "quad", "combined").contains(name)) {
            int lower = name.equals("bay") ? 3 : 5;
            int upper = name.equals("narrow") ? 3 : lower;
            int edge = lower / 2;
            for (int x : new int[]{-edge, edge}) {
                for (int z : new int[]{-edge, edge}) {
                    blocks.put(new BlockPos(x, 0, z), nozzle);
                    blocks.put(new BlockPos(x, 1, z), chamber);
                }
            }
            square(blocks, lower, 2, tank);
            blocks.put(new BlockPos(0, 3, 0), BlockSpaceProgram.SEPARATION_INTERFACE.get().defaultBlockState());
            if (name.equals("quad")) {
                for (int x : new int[]{-1, 1}) {
                    for (int z : new int[]{-1, 1}) {
                        blocks.put(new BlockPos(x, 4, z), nozzle);
                        blocks.put(new BlockPos(x, 5, z), chamber);
                    }
                }
                blocks.put(new BlockPos(0, 4, 0), tank);
                blocks.put(new BlockPos(0, 5, 0), tank);
            } else {
                blocks.put(new BlockPos(0, 4, 0), nozzle);
                blocks.put(new BlockPos(0, 5, 0), chamber);
            }
            square(blocks, upper, 6, tank);
            if (name.equals("combined")) {
                fairing(blocks, "payload", 7);
            } else {
                blocks.put(new BlockPos(0, 7, 0), seat);
            }
        } else {
            fairing(blocks, name, 1);
            blocks.put(new BlockPos(0, -1, 0), chamber);
            blocks.put(new BlockPos(0, -2, 0), nozzle);
        }
        return blocks;
    }

    private static void fairing(Map<BlockPos, BlockState> blocks, String name, int base) {
        var tank = BlockSpaceProgram.FUEL_TANK.get().defaultBlockState();
        var panel = BlockSpaceProgram.FAIRING_PANEL.get().defaultBlockState();
        var seat = BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState();
        boolean legacy = name.equals("panels");
        int width = name.equals("wide") || name.equals("offset") ? 3 : 5;
        square(blocks, width, base - 1, tank);
        var marker = legacy ? BlockSpaceProgram.SEPARATION_INTERFACE.get() : BlockSpaceProgram.PROCEDURAL_FAIRING_BASE.get();
        blocks.put(new BlockPos(0, base - 1, 0), marker.defaultBlockState());
        blocks.put(new BlockPos(0, base, 0), tank);
        int shift = name.equals("offset") ? 1 : 0;
        int side = name.equals("wide") ? 5 : 2;
        for (int x = -side / 2; x < -side / 2 + side; x++) {
            for (int z = -side / 2; z < -side / 2 + side; z++) {
                for (int y = base + 1; y < base + 3; y++) {
                    blocks.put(new BlockPos(x + shift, y, z), tank);
                }
            }
        }
        blocks.put(new BlockPos(shift, base + 3, 0), seat);
        if (legacy) {
            for (int y = base; y <= base + 5; y++) {
                for (int x = -3; x <= 2; x++) {
                    for (int z = -3; z <= 2; z++) {
                        if (x == -3 || x == 2 || z == -3 || z == 2 || y == base + 5) {
                            blocks.put(new BlockPos(x, y, z), panel);
                        }
                    }
                }
            }
        }
    }

    private static void square(Map<BlockPos, BlockState> blocks, int width, int y, BlockState state) {
        for (int x = -width / 2; x < -width / 2 + width; x++) {
            for (int z = -width / 2; z < -width / 2 + width; z++) {
                blocks.put(new BlockPos(x, y, z), state);
            }
        }
    }

    private static BlockState pointing(Block block, Direction direction) {
        return block.defaultBlockState().setValue(BlockStateProperties.FACING, direction);
    }
}