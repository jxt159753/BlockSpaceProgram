package io.github.jxt159753.blockspaceprogram.experiment.fueltank;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = FuelTankExperiment.ID, value = Dist.CLIENT)
public final class FuelTankClient {
    @SubscribeEvent
    public static void blockColors(RegisterColorHandlersEvent.Block event) {
        if (FuelTankExperiment.BASELINE) {
            return;
        }
        for (String name : new String[]{"fuel_tank", "json_tank", "separator_tank"}) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(FuelTankExperiment.ID, name));
            event.register((state, level, pos, tint) -> tint == 0 ? state.getValue(FuelTankBlock.COLOR).getTextureDiffuseColor() : -1, block);
        }
    }
}
