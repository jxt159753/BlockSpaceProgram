package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.LoadingModList;

record PlaneSeparationTestBlocks(BlockState marker, BlockState tank, BlockState separatorTank, BlockState shroud) {
    static PlaneSeparationTestBlocks load() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            var marker = Registry.register(registry, "bsp_test:separation_interface",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION));
            var tank = Registry.register(registry, "bsp_test:fuel_tank", new PlaneSeparationBlocks.Tank(BlockBehaviour.Properties.of()));
            var separatorTank = Registry.register(registry, "bsp_test:separator_tank",
                    new PlaneSeparationBlocks.SeparatorTank(BlockBehaviour.Properties.of()));
            var shroud = Registry.register(registry, "bsp_test:interstage_shroud", new PlaneSeparationBlocks.Shroud(BlockBehaviour.Properties.of()));
            return new PlaneSeparationTestBlocks(marker.defaultBlockState(), tank.defaultBlockState(),
                    separatorTank.defaultBlockState(), shroud.defaultBlockState());
        } finally {
            registry.freeze();
        }
    }
}
