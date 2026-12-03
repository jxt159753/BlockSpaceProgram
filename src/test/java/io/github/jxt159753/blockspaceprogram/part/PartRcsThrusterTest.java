package io.github.jxt159753.blockspaceprogram.part;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static org.junit.Assert.assertEquals;

public class PartRcsThrusterTest {
    private static final PartRcsThruster.Performance PROFILE = new PartRcsThruster.Performance(350, 220, 0);
    private static BlockState eastQuad;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();

        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            var quad = Registry.register(registry, ResourceLocation.parse("test:rcs_quad"),
                    new RcsQuadBlock(BlockBehaviour.Properties.of()));
            eastQuad = quad.defaultBlockState().setValue(FACING, Direction.EAST);
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void eastQuadAddsFourIndependentNozzlesAtTheModelOutlets() {
        var outlets = PartRcsThruster.bake(List.of(new HullBlock(BlockPos.ZERO, eastQuad)), state -> PROFILE);

        assertEquals(List.of(
                new PartRcsThruster(new PartEngine.Outlet(new Vec3(0.5, 1, 0.5), Direction.UP), PROFILE),
                new PartRcsThruster(new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN), PROFILE),
                new PartRcsThruster(new PartEngine.Outlet(new Vec3(0.5, 0.5, 1), Direction.SOUTH), PROFILE),
                new PartRcsThruster(new PartEngine.Outlet(new Vec3(0.5, 0.5, 0), Direction.NORTH), PROFILE)),
                outlets);
    }


}
