package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

@Mod(value = BlockSpaceProgram.MOD_ID, dist = Dist.CLIENT)
public final class DistantHorizonsExperiment {
    public DistantHorizonsExperiment(IEventBus modBus) {
        if (ModList.get().isLoaded("distanthorizons")) {
            DistantHorizonsAscent.install(modBus);
        }
    }
}
