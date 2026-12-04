package io.github.jxt159753.blockspaceprogram.part;

import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ChunkEvent;

public final class HiddenHullRecovery {
    private static BiPredicate<Level, BlockPos> inSubLevel = (level, pos) -> false;

    private HiddenHullRecovery() {}

    public static void setSubLevelLookup(BiPredicate<Level, BlockPos> lookup) {
        inSubLevel = lookup;
    }

    public static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            chunk.findBlocks(HiddenHullRecovery::isHidden, (pos, state) -> schedule(state, level, pos));
        }
    }

    public static void schedule(BlockState state, Level level, BlockPos pos) {
        if (level instanceof ServerLevel server && shouldRestore(state, server, pos)) {
            // Recheck once the plot has finished registering its blocks.
            server.scheduleTick(pos, state.getBlock(), 1);
        }
    }

    public static void restore(BlockState state, ServerLevel level, BlockPos pos) {
        if (shouldRestore(state, level, pos)) {
            var block = (HiddenHullBlock) state.getBlock();
            level.setBlock(pos, block.visibleHullState(state), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean shouldRestore(BlockState state, ServerLevel level, BlockPos pos) {
        return isHidden(state) && !inSubLevel.test(level, pos);
    }

    private static boolean isHidden(BlockState state) {
        return state.getBlock() instanceof HiddenHullBlock block && block.isHiddenState(state);
    }
}
