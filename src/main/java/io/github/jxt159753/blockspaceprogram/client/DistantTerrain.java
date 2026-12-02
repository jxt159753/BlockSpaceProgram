package io.github.jxt159753.blockspaceprogram.client;

import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

public interface DistantTerrain {
    /** Current distance for ascent rendering, in blocks, or zero when inactive. */
    int viewDistanceBlocks();

    /** Compose the sky after level rendering. Return true when the post-sky pass is handled. */
    boolean composeSky(RenderLevelStageEvent event);
}
