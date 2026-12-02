package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;

final class NoseConeSableVisibility {
    private NoseConeSableVisibility() {}

    static boolean isPlot(ClientLevel level, ChunkPos chunk) {
        if (level instanceof SubLevelContainerHolder holder) {
            var plots = holder.sable$getPlotContainer();
            return plots != null && plots.getPlot(chunk) != null;
        }
        return false;
    }
}
