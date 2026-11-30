package io.github.jxt159753.blockspaceprogram.experiment.fueltank;

import com.mojang.serialization.MapCodec;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;

public class FuelTankBlock extends Block {
    private static final MapCodec<FuelTankBlock> CODEC = simpleCodec(FuelTankBlock::new);
    private static final MapCodec<FuelTankBlock> JSON_CODEC = simpleCodec(properties -> new FuelTankBlock(properties, true));
    private static final ResourceLocation FUEL = ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "fuel");

    public static final EnumProperty<TankShape> SHAPE = EnumProperty.create("shape", TankShape.class);
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    public static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Map<Direction, BooleanProperty> CONNECTED = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.EAST, BlockStateProperties.EAST,
            Direction.SOUTH, BlockStateProperties.SOUTH, Direction.WEST, BlockStateProperties.WEST,
            Direction.UP, BlockStateProperties.UP, Direction.DOWN, BlockStateProperties.DOWN);
    private static final boolean ROUNDED_COLLISION = Boolean.getBoolean("bsp.fuelTank.roundedCollision");
    private static final VoxelShape[] OUTLINES = new VoxelShape[16];
    static {
        for (int mask = 0; mask < OUTLINES.length; mask++) {
            OUTLINES[mask] = outline(mask);
        }
    }

    private final boolean json;

    FuelTankBlock(Properties properties) {
        this(properties, false);
    }

    FuelTankBlock(Properties properties, boolean json) {
        super(properties);
        this.json = json;
        BlockState state = stateDefinition.any().setValue(SHAPE, TankShape.SQUARE).setValue(COLOR, DyeColor.WHITE);
        for (var property : CONNECTED.values()) {
            state = state.setValue(property, false);
        }
        registerDefaultState(state);
    }

    @Override
    protected MapCodec<? extends FuelTankBlock> codec() {
        return json ? JSON_CODEC : CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE, COLOR);
        CONNECTED.values().forEach(builder::add);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, context.getClickedFace());
        }
        var pos = context.getClickedPos();
        var level = context.getLevel();
        for (var side : DIRECTIONS) {
            var neighbor = level.getBlockState(pos.relative(side));
            if (touches(state, neighbor, side)) {
                state = state.setValue(SHAPE, neighbor.getValue(SHAPE)).setValue(COLOR, neighbor.getValue(COLOR));
                break;
            }
        }
        for (var side : SIDES) {
            state = connect(state, side, level.getBlockState(pos.relative(side)));
        }
        return connectVertical(state, level.getBlockState(pos.above()), level.getBlockState(pos.below()));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        if (side.getAxis().isHorizontal()) {
            state = connect(state, side, neighbor);
            return connectVertical(state, level.getBlockState(pos.above()), level.getBlockState(pos.below()));
        }
        return connect(state, side, neighbor);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> transform) {
        var result = state;
        if (state.hasProperty(BlockStateProperties.FACING)) {
            result = result.setValue(BlockStateProperties.FACING, transform.apply(state.getValue(BlockStateProperties.FACING)));
        }
        for (var side : SIDES) {
            result = result.setValue(CONNECTED.get(transform.apply(side)), state.getValue(CONNECTED.get(side)));
        }
        return result;
    }

    public static boolean connected(BlockState state, Direction side) {
        return state.getValue(CONNECTED.get(side));
    }

    private static boolean touches(BlockState state, BlockState neighbor, Direction side) {
        return neighbor.getBlock() instanceof FuelTankBlock other
                && ((FuelTankBlock) state.getBlock()).json == other.json
                && state.getOptionalValue(BlockStateProperties.FACING).orElse(null) != side
                && neighbor.getOptionalValue(BlockStateProperties.FACING).orElse(null) != side.getOpposite();
    }

    private static BlockState connect(BlockState state, Direction side, BlockState neighbor) {
        return state.setValue(CONNECTED.get(side), touches(state, neighbor, side)
                && (side.getAxis().isHorizontal() || profile(state) == profile(neighbor)));
    }

    private static BlockState connectVertical(BlockState state, BlockState above, BlockState below) {
        return connect(connect(state, Direction.UP, above), Direction.DOWN, below);
    }

    private static int profile(BlockState state) {
        int mask = 0;
        for (int i = 0; i < SIDES.size(); i++) {
            if (connected(state, SIDES.get(i))) {
                mask |= 1 << i;
            }
        }
        // These masks have the same square footprint, so they can share a vertical joint.
        return state.getValue(SHAPE) == TankShape.SQUARE || Integer.bitCount(mask) >= 3 || mask == 5 || mask == 10 ? 15 : mask;
    }

    /**
     * Freezes connections into the block states captured by a part or hull.
     * The cut predicate treats both directions across the cut as disconnected.
     */
    public static Map<BlockPos, BlockState> reconnect(Map<BlockPos, BlockState> structure,
            BiPredicate<BlockPos, BlockPos> cut) {
        var horizontal = new LinkedHashMap<>(structure);
        var air = Blocks.AIR.defaultBlockState();
        structure.forEach((pos, original) -> {
            if (original.getBlock() instanceof FuelTankBlock) {
                var state = original;
                for (var side : SIDES) {
                    var next = pos.relative(side);
                    state = connect(state, side, cut.test(pos, next) ? air : structure.getOrDefault(next, air));
                }
                horizontal.put(pos, state);
            }
        });
        var result = new LinkedHashMap<>(horizontal);
        horizontal.forEach((pos, state) -> {
            if (state.getBlock() instanceof FuelTankBlock) {
                var above = cut.test(pos, pos.above()) ? air : horizontal.getOrDefault(pos.above(), air);
                var below = cut.test(pos, pos.below()) ? air : horizontal.getOrDefault(pos.below(), air);
                result.put(pos, connectVertical(state, above, below));
            }
        });
        return result;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES[profile(state)];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ROUNDED_COLLISION ? OUTLINES[profile(state)] : Shapes.block();
    }

    private static VoxelShape outline(int mask) {
        int neighbors = Integer.bitCount(mask);
        if (neighbors >= 3 || mask == 5 || mask == 10) {
            return Shapes.block();
        }
        double x = (mask & 2) != 0 ? 1.0 : (mask & 8) != 0 ? 0.0 : 0.5;
        double z = (mask & 4) != 0 ? 1.0 : (mask & 1) != 0 ? 0.0 : 0.5;
        double radius = neighbors == 2 ? 1.0 : 0.5;
        var shape = Shapes.empty();
        for (int row = 0; row < 16; row++) {
            double dz = (row + 0.5) / 16 - z;
            double span = Math.sqrt(Math.max(0, radius * radius - dz * dz));
            int start = Math.max(0, (int) Math.ceil((x - span) * 16 - 0.5));
            int end = Math.min(16, (int) Math.floor((x + span) * 16 + 0.5));
            if (start < end) {
                shape = Shapes.or(shape, Block.box(start, 0, row, end, 16, row + 1));
            }
        }
        return shape.optimize();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            interact(server, pos, player, player.isShiftKeyDown() ? state.getValue(SHAPE).opposite() : null, null);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof DyeItem dye)) {
            return stack.isEmpty() ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                    : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel server && interact(server, pos, player, null, dye.getDyeColor())) {
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static boolean interact(ServerLevel level, BlockPos start, Player player, TankShape shape, DyeColor color) {
        boolean edit = shape != null || color != null;
        if (edit && ModList.get().isLoaded("sable") && FuelTankSable.inSubLevel(level, start)) {
            player.displayClientMessage(Component.translatable("flight.blockspaceprogram.hull_edit_locked"), true);
            return false;
        }
        var limit = ShipServerConfig.SPEC.getValues().<ModConfigSpec.IntValue>get(List.of("hull", "maxBlocks")).get();
        var cluster = cluster(level, start, limit);
        if (cluster.isEmpty()) {
            player.displayClientMessage(Component.translatable("tank.bsp_fuel_tank.limit", limit), true);
            return false;
        }
        if (!edit) {
            double fuel = cluster.values().stream().mapToDouble(state -> BlockPartProperties.get(state).fuelCapacity()
                    .getOrDefault(FUEL, 0.0)).sum();
            player.displayClientMessage(Component.translatable("tank.bsp_fuel_tank.capacity", cluster.size(), fuel), true);
            return false;
        }
        if (!player.getAbilities().mayBuild || cluster.keySet().stream().anyMatch(pos -> !level.mayInteract(player, pos))) {
            return false;
        }
        cluster.replaceAll((pos, state) -> shape != null ? state.setValue(SHAPE, shape) : state.setValue(COLOR, color));
        var next = shape == null ? cluster : reconnect(cluster, (first, second) -> false);
        boolean changed = false;
        for (var entry : next.entrySet()) {
            changed |= level.setBlock(entry.getKey(), entry.getValue(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
        return changed;
    }

    private static Map<BlockPos, BlockState> cluster(ServerLevel level, BlockPos start, int maxBlocks) {
        var seen = new LinkedHashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        var tanks = new LinkedHashMap<BlockPos, BlockState>();
        pending.add(start);
        seen.add(start);
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            var state = level.getBlockState(pos);
            tanks.put(pos, state);
            for (var side : DIRECTIONS) {
                var adjacent = pos.relative(side);
                if (!level.hasChunkAt(adjacent)) {
                    if (connected(state, side)) {
                        return Map.of();
                    }
                } else if (touches(state, level.getBlockState(adjacent), side) && seen.add(adjacent)) {
                    if (seen.size() > maxBlocks) {
                        return Map.of();
                    }
                    pending.add(adjacent);
                }
            }
        }
        return tanks;
    }
}
