package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

public final class PlaneSeparationBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(BlockSpaceProgram.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(BlockSpaceProgram.MOD_ID);
    private static final Direction[] SIDES = Direction.values();
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    public static final IntegerProperty CONNECTIONS = IntegerProperty.create("connections", 0, 63);
    public static final IntegerProperty EXPOSED_SIDES = IntegerProperty.create("exposed_sides", 0, 15);

    public static final DeferredBlock<Tank> FUEL_TANK = BLOCKS.registerBlock(
            "fuel_tank", Tank::new, properties());
    public static final DeferredBlock<SeparatorTank> SEPARATOR_TANK = BLOCKS.registerBlock(
            "separator_tank", SeparatorTank::new, properties());
    public static final DeferredBlock<Shroud> SHROUD = BLOCKS.registerBlock(
            "interstage_shroud", Shroud::new, properties());

    static {
        ITEMS.registerSimpleBlockItem(FUEL_TANK);
        ITEMS.registerSimpleBlockItem(SEPARATOR_TANK);
        ITEMS.registerSimpleBlockItem(SHROUD);
    }

    private PlaneSeparationBlocks() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    private static Block.Properties properties() {
        return Block.Properties.of().strength(2.0F).noOcclusion();
    }

    public enum Shape implements StringRepresentable {
        SQUARE("square"), ROUNDED("rounded");

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static boolean isShroud(BlockState state) {
        return state.getBlock() instanceof Shroud;
    }

    @Nullable
    public static Direction shroudSupport(BlockState state) {
        return isShroud(state) ? state.getValue(BlockStateProperties.FACING).getOpposite() : null;
    }

    @Nullable
    public static Direction separatorNormal(BlockState state) {
        return state.getBlock() instanceof SeparatorTank ? state.getValue(BlockStateProperties.FACING) : null;
    }

    public static int sideBit(Direction side) {
        return switch (side) {
            case NORTH -> 1;
            case EAST -> 2;
            case SOUTH -> 4;
            case WEST -> 8;
            case UP -> 16;
            case DOWN -> 32;
        };
    }

    private static boolean joinsTank(BlockState first, @Nullable BlockState second, Direction side) {
        return second != null && second.getBlock() instanceof Tank && separatorNormal(first) != side
                && separatorNormal(second) != side.getOpposite();
    }

    /** Store the new ends in the snapshot so moving and splitting a ship needs no neighbor updates. */
    public static Map<BlockPos, BlockState> segmentStates(Map<BlockPos, BlockState> region) {
        Map<BlockPos, BlockState> updated = null;
        for (var entry : region.entrySet()) {
            var state = entry.getValue();
            if (!(state.getBlock() instanceof Tank)) {
                continue;
            }
            int connections = 0;
            for (var side : SIDES) {
                if (joinsTank(state, region.get(entry.getKey().relative(side)), side)) {
                    connections |= sideBit(side);
                }
            }
            if (connections != state.getValue(CONNECTIONS)) {
                if (updated == null) {
                    updated = new HashMap<>(region);
                }
                updated.put(entry.getKey(), state.setValue(CONNECTIONS, connections));
            }
        }
        return updated == null ? region : updated;
    }

    private abstract static class ShellBlock extends Block {
        ShellBlock(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(SHAPE, Shape.SQUARE).setValue(COLOR, DyeColor.WHITE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(SHAPE, COLOR);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            var face = context.getClickedFace();
            var support = context.getLevel().getBlockState(context.getClickedPos().relative(face.getOpposite()));
            var state = defaultBlockState();
            if (support.getBlock() instanceof ShellBlock) {
                state = state.setValue(SHAPE, support.getValue(SHAPE)).setValue(COLOR, support.getValue(COLOR));
            }
            return state.hasProperty(BlockStateProperties.FACING) ? state.setValue(BlockStateProperties.FACING, face) : state;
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
            var maskProperty = state.hasProperty(CONNECTIONS) ? CONNECTIONS : EXPOSED_SIDES;
            int oldMask = state.getValue(maskProperty);
            int newMask = 0;
            for (var side : SIDES) {
                if ((oldMask & sideBit(side)) != 0) {
                    newMask |= sideBit(transform.apply(side));
                }
            }
            state = state.setValue(maskProperty, newMask);
            return state.hasProperty(BlockStateProperties.FACING)
                    ? state.setValue(BlockStateProperties.FACING, transform.apply(state.getValue(BlockStateProperties.FACING))) : state;
        }
    }

    public static class Tank extends ShellBlock {
        public Tank(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(CONNECTIONS, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(CONNECTIONS);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            var state = super.getStateForPlacement(context);
            int connections = 0;
            for (var side : SIDES) {
                if (joinsTank(state, context.getLevel().getBlockState(context.getClickedPos().relative(side)), side)) {
                    connections |= sideBit(side);
                }
            }
            return state.setValue(CONNECTIONS, connections);
        }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                BlockPos pos, BlockPos adjacent) {
            int bit = sideBit(side);
            int connections = state.getValue(CONNECTIONS);
            return state.setValue(CONNECTIONS, joinsTank(state, neighbor, side) ? connections | bit : connections & ~bit);
        }
    }

    public static final class SeparatorTank extends Tank {
        public SeparatorTank(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(BlockStateProperties.FACING);
        }
    }

    public static final class Shroud extends ShellBlock {
        public Shroud(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP).setValue(EXPOSED_SIDES, 15));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(BlockStateProperties.FACING, EXPOSED_SIDES);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            var state = super.getStateForPlacement(context);
            var support = context.getLevel().getBlockState(context.getClickedPos().relative(shroudSupport(state)));
            if (support.getBlock() instanceof Tank) {
                return state.setValue(EXPOSED_SIDES, ~support.getValue(CONNECTIONS) & 15);
            }
            return isShroud(support) ? state.setValue(EXPOSED_SIDES, support.getValue(EXPOSED_SIDES)) : state;
        }
    }
}
