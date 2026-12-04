package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

public record RocketFuel(ResourceLocation fuel, double kgPerMb) {
    private static final Codec<RocketFuel> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("fuel").forGetter(RocketFuel::fuel),
            Codec.doubleRange(Double.MIN_VALUE, Double.MAX_VALUE).fieldOf("kg_per_mb").forGetter(RocketFuel::kgPerMb)
    ).apply(instance, RocketFuel::new));
    private static final DataMapType<Fluid, RocketFuel> DATA_MAP = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "rocket_fuel"), Registries.FLUID, CODEC).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(DATA_MAP);
    }

    @Nullable
    public static RocketFuel lookup(Fluid fluid) {
        return fluid.builtInRegistryHolder().getData(DATA_MAP);
    }
}
