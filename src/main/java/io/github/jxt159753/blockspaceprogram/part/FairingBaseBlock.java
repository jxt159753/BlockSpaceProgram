package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A separation connector that stores the enclosing fairing's nose style. */
public final class FairingBaseBlock extends PartConnectorBlock {
    public FairingBaseBlock(Properties properties) {
        super(properties, PartConnector.Kind.SEPARATION);
        registerDefaultState(defaultBlockState().setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.OGIVE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NoseConeBlock.STYLE);
    }
}
