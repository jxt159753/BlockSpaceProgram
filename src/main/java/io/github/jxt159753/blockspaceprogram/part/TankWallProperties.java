package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;

public record TankWallProperties(ResourceLocation fuel, double capacityPerCell) {
    public static final TagKey<Block> WALLS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "tank_walls"));
    static final Codec<Double> CELL_CAPACITY = Codec.doubleRange(0, Double.MAX_VALUE);
    private static final Codec<TankWallProperties> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("fuel").forGetter(TankWallProperties::fuel),
            CELL_CAPACITY.fieldOf("capacity_per_cell").forGetter(TankWallProperties::capacityPerCell)
    ).apply(instance, TankWallProperties::new));
    private static final DataMapType<Block, TankWallProperties> DATA_MAP = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "tank_wall"), Registries.BLOCK, CODEC)
            .synced(CODEC, false).build();

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(DATA_MAP);
    }

    @Nullable
    static TankWallProperties lookup(BlockState state) {
        return state.is(WALLS) ? state.getBlockHolder().getData(DATA_MAP) : null;
    }
}
