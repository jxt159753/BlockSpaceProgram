package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class DockingAssistExperiment {
    private DockingAssistExperiment() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!Boolean.getBoolean("bsp.dockingAssist.verify")) {
            return;
        }
        if (ModList.get().isLoaded("sable")) {
            DockingAssistTrials.start(event.getServer());
        } else {
            LogUtils.getLogger().info("DOCKING_ASSIST SKIP: server loaded without Sable");
            event.getServer().halt(false);
        }
    }
}
