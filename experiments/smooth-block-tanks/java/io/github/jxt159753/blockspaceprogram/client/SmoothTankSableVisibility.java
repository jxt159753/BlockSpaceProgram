package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder;
import dev.ryanhcode.sable.sublevel.render.vanilla.SingleBlockSubLevelWrapper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;

final class SmoothTankSableVisibility {
    private SmoothTankSableVisibility() {}

    static boolean isPlot(BlockAndTintGetter view, BlockPos pos) {
        if (view instanceof SingleBlockSubLevelWrapper) {
            return true;
        }
        if (view instanceof SubLevelContainerHolder holder) {
            var container = holder.sable$getPlotContainer();
            return container != null && container.getPlot(new ChunkPos(pos)) != null;
        }
        return false;
    }
}
