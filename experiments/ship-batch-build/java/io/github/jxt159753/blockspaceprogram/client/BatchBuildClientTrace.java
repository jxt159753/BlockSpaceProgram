package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class BatchBuildClientTrace {
    private BatchBuildClientTrace() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("bsp.shipBatchBuild.observe") || !ModList.get().isLoaded("sable")) {
            return;
        }
        SableObserver.observe();
    }

    private static final class SableObserver {
        private static final Set<UUID> REPORTED = new HashSet<>();
        private static ClientLevel reportedLevel;

        private static void observe() {
            var minecraft = Minecraft.getInstance();
            var level = minecraft.level;
            if (reportedLevel != level) {
                REPORTED.clear();
                reportedLevel = level;
            }
            if (level == null || minecraft.player == null) {
                return;
            }
            var container = SubLevelContainer.getContainer(level);
            if (container == null) {
                return;
            }
            for (var candidate : container.getAllSubLevels()) {
                if (candidate instanceof ClientSubLevel subLevel && subLevel.isFinalized()
                        && REPORTED.add(subLevel.getUniqueId())) {
                    LogUtils.getLogger().info("BSP342 client player={} body={} {}", minecraft.player.getGameProfile().getName(),
                            subLevel.getUniqueId(), ShipBuildTrace.contents(subLevel.getPlot()));
                }
            }
        }
    }
}
