package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipAssemblerItem;
import io.github.jxt159753.blockspaceprogram.part.PartTooltips;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = BlockSpaceProgram.MOD_ID, dist = Dist.CLIENT)
public final class BlockSpaceProgramClient {
    public BlockSpaceProgramClient(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ShipClientConfig.SPEC);
        ShipAssemblerItem.setCreativeTooltips(() -> {
            var player = Minecraft.getInstance().player;
            return player != null && player.isCreative();
        });
        PartTooltips.setDetailsKey(Screen::hasShiftDown);
        NeoForge.EVENT_BUS.addListener(VanillaBlockTooltips::append);
    }
}
