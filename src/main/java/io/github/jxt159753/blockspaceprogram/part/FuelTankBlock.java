package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FuelTankBlock extends Block {
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    private static final Direction[] DIRECTIONS = Direction.values();

    public FuelTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SHAPE, Shape.SQUARE).setValue(COLOR, DyeColor.WHITE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE, COLOR);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        if (!context.replacingClickedOnBlock()) {
            var clicked = context.getClickedPos().relative(context.getClickedFace().getOpposite());
            var neighbor = context.getLevel().getBlockState(clicked);
            if (neighbor.getBlock() instanceof FuelTankBlock) {
                return state.setValue(SHAPE, neighbor.getValue(SHAPE)).setValue(COLOR, neighbor.getValue(COLOR));
            }
        }
        return state;
    }

    public static boolean connects(BlockState state, BlockState neighbor, Direction side) {
        return state.getBlock() instanceof FuelTankBlock tank && neighbor.getBlock() instanceof FuelTankBlock other
                && tank.connectsOnFace(state, neighbor, side) && other.connectsOnFace(neighbor, state, side.getOpposite());
    }

    protected boolean connectsOnFace(BlockState state, BlockState neighbor, Direction face) {
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.hasProperty(BlockStateProperties.FACING)
                ? state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING))) : state;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.hasProperty(BlockStateProperties.FACING)
                ? state.setValue(BlockStateProperties.FACING, mirror.mirror(state.getValue(BlockStateProperties.FACING))) : state;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(SHAPE) == Shape.ROUNDED ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        // Both profiles occupy the same opaque cell.
        return level.getMaxLightLevel();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            if (player.isShiftKeyDown()) {
                editCluster(server, pos, player, SHAPE, state.getValue(SHAPE).opposite());
            } else {
                var tanks = collect(server, pos, player);
                if (!tanks.isEmpty()) {
                    var fuelTanks = tanks.values().stream().filter(tank -> !(tank.getBlock() instanceof InterstageShroudBlock)).toList();
                    double capacity = fuelTanks.stream()
                            .flatMap(tank -> BlockPartProperties.get(tank).fuelCapacity().values().stream())
                            .mapToDouble(Double::doubleValue).sum();
                    player.displayClientMessage(Component.translatable("tank.blockspaceprogram.capacity", fuelTanks.size(), capacity), true);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof DyeItem dye)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && editCluster(server, pos, player, COLOR, dye.getDyeColor())) {
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static <T extends Comparable<T>> boolean editCluster(ServerLevel level, BlockPos start, Player player,
            Property<T> property, T value) {
        if (!player.getAbilities().mayBuild) {
            return false;
        }
        var tanks = collect(level, start, player);
        if (tanks.keySet().stream().anyMatch(pos -> !level.mayInteract(player, pos))) {
            return false;
        }
        boolean changed = false;
        for (var entry : tanks.entrySet()) {
            var state = entry.getValue();
            var updated = state.setValue(property, value);
            if (updated != state) {
                changed |= level.setBlock(entry.getKey(), updated, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            }
        }
        return changed;
    }

    private static Map<BlockPos, BlockState> collect(ServerLevel level, BlockPos start, Player player) {
        int limit = BlockSpaceProgram.maxHullBlocks();
        var tanks = new HashMap<BlockPos, BlockState>();
        // Search the loaded chunks before applying any changes to the group.
        var chunks = new Long2ObjectOpenHashMap<LevelChunk>();
        var pending = new ArrayDeque<BlockPos>();
        tanks.put(start, level.getBlockState(start));
        pending.add(start);
        var next = new BlockPos.MutableBlockPos();
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            var state = tanks.get(pos);
            for (var side : DIRECTIONS) {
                next.setWithOffset(pos, side);
                if (level.isOutsideBuildHeight(next) || tanks.containsKey(next)) {
                    continue;
                }
                int chunkX = SectionPos.blockToSectionCoord(next.getX());
                int chunkZ = SectionPos.blockToSectionCoord(next.getZ());
                long chunkKey = ChunkPos.asLong(chunkX, chunkZ);
                var chunk = chunks.get(chunkKey);
                if (chunk == null) {
                    chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                    if (chunk == null) {
                        player.displayClientMessage(Component.translatable("tank.blockspaceprogram.unloaded"), true);
                        return Map.of();
                    }
                    chunks.put(chunkKey, chunk);
                }
                var neighbor = chunk.getBlockState(next);
                if (connects(state, neighbor, side)) {
                    if (tanks.size() == limit) {
                        player.displayClientMessage(Component.translatable("tank.blockspaceprogram.limit", limit), true);
                        return Map.of();
                    }
                    var adjacent = next.immutable();
                    tanks.put(adjacent, neighbor);
                    pending.add(adjacent);
                }
            }
        }
        return tanks;
    }

    public enum Shape implements StringRepresentable {
        SQUARE("square"), ROUNDED("rounded");

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        Shape opposite() {
            return this == SQUARE ? ROUNDED : SQUARE;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
