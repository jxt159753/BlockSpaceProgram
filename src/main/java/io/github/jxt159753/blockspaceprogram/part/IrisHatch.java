package io.github.jxt159753.blockspaceprogram.part;

import static io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.MODE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock.Mode;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The blades and the previous redstone input belong only to cells in hatch mode. */
public final class IrisHatch extends BlockEntity {
    private boolean powered;

    public IrisHatch(BlockPos pos, BlockState state) {
        super(BlockSpaceProgram.IRIS_HATCH_ENTITY.get(), pos, state);
    }

    @Override
    public boolean isValidBlockState(BlockState state) {
        // The block ID stays the same when a wrench turns a hatch back into a port.
        return DockingInterfaceBlock.isHatch(state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && getBlockState().getValue(MODE) == Mode.OPEN) {
            powered = server.hasNeighborSignal(worldPosition);
        }
    }

    public static Direction right(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    public static Direction up(Direction.Axis axis) {
        return axis == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
    }

    public static NozzleSquare layout(Function<BlockPos, BlockState> lookup, BlockPos pos, BlockState state) {
        var axis = state.getValue(FACING).getAxis();
        var cursor = new BlockPos.MutableBlockPos();
        return IrisHatchLayout.group((x, y, side) -> {
            var cell = lookup.apply(cursor.set(pos).move(right(axis), x + side.dx).move(up(axis), y + side.dz));
            return cell != null && DockingInterfaceBlock.isHatch(cell) && cell.getValue(FACING).getAxis() == axis;
        });
    }

    static void updateDoor(ServerLevel level, BlockPos pos, BlockState state, boolean manual) {
        var group = layout(level::getBlockState, pos, state);
        var axis = state.getValue(FACING).getAxis();
        var origin = pos.relative(right(axis), -group.column()).relative(up(axis), -group.row());
        var cells = new BlockPos[group.size() * group.size()];
        int before = 0, after = 0;
        for (int i = 0; i < cells.length; i++) {
            var cell = origin.relative(right(axis), i % group.size()).relative(up(axis), i / group.size());
            cells[i] = cell;
            if (level.getBlockEntity(cell) instanceof IrisHatch hatch) {
                if (hatch.powered) before |= 1 << i;
                hatch.powered = level.hasNeighborSignal(cell);
                if (hatch.powered) after |= 1 << i;
            }
        }
        boolean open = IrisHatchLayout.open(level.getBlockState(origin).getValue(MODE) == Mode.OPEN, manual, before, after);
        boolean changed = false;
        for (var cell : cells) {
            var current = level.getBlockState(cell);
            var next = current.setValue(MODE, open ? Mode.OPEN : Mode.CLOSED);
            if (current != next) changed |= level.setBlock(cell, next, Block.UPDATE_CLIENTS);
        }
        if (changed) {
            var sound = open ? BlockSpaceProgram.IRIS_OPEN : BlockSpaceProgram.IRIS_CLOSE;
            level.playSound(null, cells[cells.length / 2], sound.get(), SoundSource.BLOCKS, 0.8F, 1);
        }
    }
}
