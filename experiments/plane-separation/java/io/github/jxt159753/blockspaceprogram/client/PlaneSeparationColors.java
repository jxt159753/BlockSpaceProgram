package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class PlaneSeparationColors {
    private PlaneSeparationColors() {}

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> index == 0
                ? state.getValue(PlaneSeparationBlocks.COLOR).getTextureDiffuseColor() : -1,
                PlaneSeparationBlocks.FUEL_TANK.get(), PlaneSeparationBlocks.SEPARATOR_TANK.get(), PlaneSeparationBlocks.SHROUD.get());
    }
}
