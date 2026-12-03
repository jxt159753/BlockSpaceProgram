package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class RadioisotopeGeneratorBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(
            box(2, 0, 2, 14, 2, 14), box(2, 14, 2, 14, 16, 14),
            box(3, 2, 1, 13, 14, 15), box(1, 2, 3, 15, 14, 13));

    public RadioisotopeGeneratorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
