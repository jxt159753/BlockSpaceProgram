package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

public abstract class ConnectedHullBlock extends Block {
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class, Shape.SQUARE, Shape.ROUNDED);
    public static final EnumProperty<Shape> SMOOTH_SHAPE = EnumProperty.create("shape", Shape.class);
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static BiPredicate<Level, BlockPos> inSubLevel = (level, pos) -> false;

    private final String messagePrefix;

    protected ConnectedHullBlock(Properties properties, String messagePrefix) {
        super(properties);
        this.messagePrefix = messagePrefix;
        registerDefaultState(defaultBlockState().setValue(shapeProperty(), Shape.SQUARE).setValue(COLOR, DyeColor.WHITE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(shapeProperty(), COLOR);
    }

    protected EnumProperty<Shape> shapeProperty() {
        return SHAPE;
    }

    public static Shape shape(BlockState state) {
        return state.getValue(((ConnectedHullBlock) state.getBlock()).shapeProperty());
    }

    public static void setSubLevelLookup(BiPredicate<Level, BlockPos> lookup) {
        inSubLevel = lookup;
    }

    public static boolean isHidden(BlockState state) {
        return state.getBlock() instanceof ConnectedHullBlock && shape(state) == Shape.HIDDEN;
    }

    public static BlockState visibleState(BlockState state) {
        return isHidden(state) ? state.setValue(SMOOTH_SHAPE, Shape.SMOOTH) : state;
    }

    public static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            chunk.findBlocks(ConnectedHullBlock::isHidden, (pos, state) -> {
                if (!inSubLevel.test(level, pos)) {
                    level.scheduleTick(pos, state.getBlock(), 1);
                }
            });
        }
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return isHidden(state) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        if (level instanceof ServerLevel && isHidden(state) && !inSubLevel.test(level, pos)) {
            // Recheck once the plot has finished registering its blocks.
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isHidden(state) && !inSubLevel.test(level, pos)) {
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (isHidden(state)) {
            // A block-state item component can override the shape selected by getStateForPlacement.
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        var stack = super.getCloneItemStack(level, pos, state);
        if (shape(visibleState(state)) == Shape.SMOOTH) {
            stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(SMOOTH_SHAPE, Shape.SMOOTH));
        }
        return stack;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return super.getDrops(visibleState(state), params);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        if (!context.replacingClickedOnBlock()) {
            var clicked = context.getClickedPos().relative(context.getClickedFace().getOpposite());
            var neighbor = context.getLevel().getBlockState(clicked);
            if (inheritsAppearance(neighbor.getBlock())) {
                var shape = shape(visibleState(neighbor));
                var property = shapeProperty();
                return state.setValue(property, property.getPossibleValues().contains(shape) ? shape : Shape.ROUNDED)
                        .setValue(COLOR, neighbor.getValue(COLOR));
            }
        }
        return state;
    }

    protected abstract boolean inheritsAppearance(Block block);

    protected abstract boolean connectsTo(BlockState state, BlockState neighbor, Direction side);

    public abstract Component selectionStatus(Collection<BlockState> blocks);

    protected boolean supportsLayer(BlockState state) {
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            var selection = collect(server, pos, state, Scope.GROUP, BlockSpaceProgram.maxHullBlocks());
            player.displayClientMessage(selection.error() != null
                    ? selection.error() : selectionStatus(selection.blocks().values()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof DyeItem dye)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && edit(server, player, Map.of(pos, state), COLOR, dye.getDyeColor())) {
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    public static boolean canEdit(Level level, Player player, Collection<BlockPos> positions) {
        return player.getAbilities().mayBuild && positions.stream().allMatch(pos -> level.mayInteract(player, pos));
    }

    public static <T extends Comparable<T>> boolean edit(ServerLevel level, Player player,
            Map<BlockPos, BlockState> blocks, Property<T> property, T value) {
        return edit(level, player, blocks, state -> state.setValue(property, value));
    }

    public static void editShape(ServerLevel level, Player player, Map<BlockPos, BlockState> blocks, BlockState target) {
        var targetShape = ((ConnectedHullBlock) target.getBlock()).shapeProperty();
        var next = nextShape(target);
        boolean changed = edit(level, player, blocks, state -> {
            var property = ((ConnectedHullBlock) state.getBlock()).shapeProperty();
            return state.setValue(property, property == targetShape ? next : nextShape(state));
        });
        if (changed) {
            player.displayClientMessage(Component.translatable("wrench.blockspaceprogram.shape_changed", next.label()), true);
        }
    }

    private static Shape nextShape(BlockState state) {
        return switch (shape(state)) {
            case SQUARE -> Shape.ROUNDED;
            case ROUNDED -> state.hasProperty(SMOOTH_SHAPE) ? Shape.SMOOTH : Shape.SQUARE;
            case SMOOTH, HIDDEN -> Shape.SQUARE;
        };
    }

    private static boolean edit(ServerLevel level, Player player, Map<BlockPos, BlockState> blocks,
            UnaryOperator<BlockState> operation) {
        if (!canEdit(level, player, blocks.keySet())) {
            return false;
        }
        boolean changed = false;
        for (var entry : blocks.entrySet()) {
            var state = entry.getValue();
            var updated = operation.apply(state);
            if (updated != state) {
                changed |= level.setBlock(entry.getKey(), updated, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            }
        }
        return changed;
    }

    public Selection collect(Level level, BlockPos start, BlockState state, Scope scope, int groupLimit) {
        if (scope == Scope.SINGLE) {
            return new Selection(Map.of(start, state), null);
        }
        boolean layer = scope == Scope.LAYER;
        if (layer && !supportsLayer(state)) {
            return Selection.rejected(Component.translatable("wrench.blockspaceprogram.layer_vertical"));
        }
        return collect(level, start, state, layer ? HORIZONTAL : DIRECTIONS, layer ? -1 : groupLimit, messagePrefix,
                (current, neighbor, side) -> connectsTo(current, neighbor, side) && (!layer || canSelectLayer(neighbor)));
    }

    public static Selection collectLayer(Level level, BlockPos start, BlockState state, int limit,
            Predicate<BlockState> allowed, String messagePrefix) {
        if (!canSelectLayer(state)) {
            return Selection.rejected(Component.translatable("wrench.blockspaceprogram.layer_vertical"));
        }
        return collect(level, start, state, HORIZONTAL, limit, messagePrefix,
                (current, neighbor, side) -> allowed.test(neighbor) && canSelectLayer(neighbor)
                        && connectsInLayer(current, neighbor, side));
    }

    private static boolean canSelectLayer(BlockState state) {
        return !(state.getBlock() instanceof ConnectedHullBlock hull) || hull.supportsLayer(state);
    }

    private static boolean connectsInLayer(BlockState state, BlockState neighbor, Direction side) {
        if (state.getBlock() instanceof ConnectedHullBlock hull) {
            return hull.connectsTo(state, neighbor, side);
        }
        return neighbor.is(state.getBlock()) || state.is(TankWallProperties.WALLS) && neighbor.is(TankWallProperties.WALLS);
    }

    private static Selection collect(Level level, BlockPos start, BlockState state, Direction[] directions,
            int limit, String messagePrefix, Connection connection) {
        var blocks = new HashMap<BlockPos, BlockState>();
        // Use loaded chunks on both sides so previewing or editing never loads terrain.
        var chunks = new Long2ObjectOpenHashMap<LevelChunk>();
        var pending = new ArrayDeque<BlockPos>();
        blocks.put(start, state);
        pending.add(start);
        var next = new BlockPos.MutableBlockPos();
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            var current = blocks.get(pos);
            for (var side : directions) {
                next.setWithOffset(pos, side);
                if (level.isOutsideBuildHeight(next) || blocks.containsKey(next)) {
                    continue;
                }
                int chunkX = SectionPos.blockToSectionCoord(next.getX());
                int chunkZ = SectionPos.blockToSectionCoord(next.getZ());
                long chunkKey = ChunkPos.asLong(chunkX, chunkZ);
                var chunk = chunks.get(chunkKey);
                if (chunk == null) {
                    chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                    if (chunk == null) {
                        return Selection.rejected(Component.translatable(messagePrefix + ".unloaded"));
                    }
                    chunks.put(chunkKey, chunk);
                }
                var neighbor = chunk.getBlockState(next);
                if (!connection.connects(current, neighbor, side)) {
                    continue;
                }
                if (blocks.size() == limit) {
                    return Selection.rejected(Component.translatable(messagePrefix + ".limit", limit));
                }
                var adjacent = next.immutable();
                blocks.put(adjacent, neighbor);
                pending.add(adjacent);
            }
        }
        return new Selection(blocks, null);
    }

    private interface Connection {
        boolean connects(BlockState state, BlockState neighbor, Direction side);
    }

    public record Selection(Map<BlockPos, BlockState> blocks, @Nullable Component error) {
        private static Selection rejected(Component error) {
            return new Selection(Map.of(), error);
        }
    }

    public enum Scope implements StringRepresentable {
        SINGLE("single"), LAYER("layer"), GROUP("group");

        private final String name;

        Scope(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public Component label() {
            return Component.translatable("wrench.blockspaceprogram.scope." + name);
        }
    }
}
