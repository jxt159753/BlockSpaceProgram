package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

public final class SableHighAltitudeChunks {
    private SableHighAltitudeChunks() {}

    public static boolean aboveTerrainSections(ServerLevel level, UUID subLevelId) {
        var container = SubLevelContainer.getContainer(level);
        var subLevel = container == null ? null : container.getSubLevel(subLevelId);
        // Sable expands the bounds by one block after applying its vertical lookahead.
        double minY = level.getMaxBuildHeight() + PhysicsChunkTicketManager.MAX_PREDICTION_DISTANCE + 1.0;
        return subLevel != null && !subLevel.isRemoved() && subLevel.boundingBox().minY() >= minY;
    }
}
