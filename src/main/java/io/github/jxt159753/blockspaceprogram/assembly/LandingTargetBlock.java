package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A landing marker or one member of a connected launch pad. */
public class LandingTargetBlock extends Block {
    private final boolean pad;

    public LandingTargetBlock(Properties properties) {
        this(properties, false);
    }

    LandingTargetBlock(Properties properties, boolean pad) {
        super(properties);
        this.pad = pad;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            LandingSites.get(server).update(pos, pad, true);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (level instanceof ServerLevel server && !replacement.is(this)) {
            LandingSites.get(server).update(pos, pad, false);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
