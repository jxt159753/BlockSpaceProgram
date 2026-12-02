package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ProbeCoreBlockRegistration {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "probe_core");
    private static Block block;
    private static Item item;

    private ProbeCoreBlockRegistration() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, registry -> {
            block = new Block(BlockBehaviour.Properties.of().strength(2).sound(SoundType.METAL));
            registry.register(ID, block);
        });
        event.register(Registries.ITEM, registry -> {
            item = new PartBlockItem(block, new Item.Properties(), 1);
            registry.register(ID, item);
        });
    }

    @SubscribeEvent
    public static void populateCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().equals(ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "main"))) {
            event.accept(item);
        }
    }
}
