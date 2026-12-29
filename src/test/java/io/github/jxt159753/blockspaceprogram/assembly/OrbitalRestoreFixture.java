package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Use the production layout codec and item component without starting a modded server. */
public final class OrbitalRestoreFixture {
    private OrbitalRestoreFixture() {}

    public static void registerLayout() {
        var components = (MappedRegistry<DataComponentType<?>>) BuiltInRegistries.DATA_COMPONENT_TYPE;
        var id = BlockSpaceProgram.FLIGHT_LAYOUT.getId();
        if (components.containsKey(id)) return;
        components.unfreeze();
        try {
            Registry.register(components, id, DataComponentType.<ShipDesign>builder()
                    .persistent(ShipDesign.FLIGHT_CODEC).networkSynchronized(ShipDesign.FLIGHT_STREAM_CODEC).build());
        } finally {
            components.freeze();
        }
    }

    public static ShipDesign poweredHull(int count) {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int i = 0; i < count; i++) {
            blocks.put(new BlockPos(i % 40, i / 40 % 40, i / 1600), Blocks.STONE.defaultBlockState());
        }
        var hull = HullRegion.capture(blocks, BlockPos.ZERO);
        var tag = (CompoundTag) HullRegion.CODEC.encodeStart(NbtOps.INSTANCE, hull).getOrThrow();
        var properties = tag.getCompound("summary").getCompound("properties");
        properties.putDouble("electric_capacity", 200);
        properties.putDouble("generator_power", 100);
        var powered = HullRegion.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        return new ShipDesign(List.of(ShipDesign.Node.hull(powered, BlockPos.ZERO)), List.of(), 1);
    }
}
