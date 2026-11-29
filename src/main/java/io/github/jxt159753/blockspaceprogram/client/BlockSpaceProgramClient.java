package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(value = BlockSpaceProgram.MOD_ID, dist = Dist.CLIENT)
public final class BlockSpaceProgramClient {
    public BlockSpaceProgramClient(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ShipClientConfig.SPEC);
    }
}
