package io.github.jxt159753.blockspaceprogram.experiment.batch;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.BatchBuildCommands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class BatchBuildExperiment {
    private BatchBuildExperiment() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (Boolean.getBoolean("bsp.handoff.fixture") && ModList.get().isLoaded("sable")) {
            BatchBuildCommands.register(event);
        }
    }
}