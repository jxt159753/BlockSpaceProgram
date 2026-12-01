package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class ProceduralShellMaterials {
    private static final Codec<Double> VALUE = Codec.doubleRange(0, 1_000_000);
    private static final Codec<Material> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VALUE.fieldOf("surface_density").forGetter(Material::surfaceDensity),
            VALUE.fieldOf("volume_density").forGetter(Material::volumeDensity),
            VALUE.fieldOf("heat_resistance").forGetter(Material::heat),
            VALUE.fieldOf("drag_coefficient").forGetter(Material::drag)
    ).apply(instance, Material::new));
    private static final DataMapType<Block, Material> MATERIALS = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "procedural_shells"),
            Registries.BLOCK, CODEC).build();
    private static final Material COVER = new Material(10, 0, 1400, 1);
    private static final Material TANK = new Material(4, 2, 1400, 1);

    private ProceduralShellMaterials() {}

    @SubscribeEvent
    public static void register(RegisterDataMapTypesEvent event) {
        event.register(MATERIALS);
    }

    public static Material get(Block block) {
        var material = block.builtInRegistryHolder().getData(MATERIALS);
        return material != null ? material : block == BlockSpaceProgram.FUEL_TANK.get() ? TANK : COVER;
    }

    public record Material(double surfaceDensity, double volumeDensity, double heat, double drag) {}
}