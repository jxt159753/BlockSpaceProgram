package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.world.level.block.state.BlockState;

/**
 * A hull block with a hidden state used when a ship renders its shell.
 * Its placement and scheduled tick hooks use {@link HiddenHullRecovery}.
 */
public interface HiddenHullBlock {
    boolean isHiddenState(BlockState state);

    BlockState visibleHullState(BlockState state);
}
