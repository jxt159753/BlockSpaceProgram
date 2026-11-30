package io.github.jxt159753.blockspaceprogram.experiment.fueltank;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(FuelTankExperiment.ID)
public final class FuelTankExperiment {
    public static final String ID = "bsp_fuel_tank";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);

    public static final boolean BASELINE = Boolean.getBoolean("bsp.fuelTank.baseline");

    public FuelTankExperiment(IEventBus bus) {
        if (!BASELINE) {
            ITEMS.registerSimpleBlockItem(BLOCKS.registerBlock("fuel_tank", FuelTankBlock::new, properties()));
            ITEMS.registerSimpleBlockItem(BLOCKS.registerBlock("json_tank", properties -> new FuelTankBlock(properties, true), properties()));
            ITEMS.registerSimpleBlockItem(BLOCKS.registerBlock("separator_tank", SeparatorTankBlock::new, properties()));
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().strength(1.5F).noOcclusion();
    }
}
