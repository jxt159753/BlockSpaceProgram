package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

/** Keep the grille out of the plot mesh. The ship renderer reuses its baked model at the hinge. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class GridFinBlockModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Boolean> ANIMATED = new ModelProperty<>();
    static final ModelData ANIMATED_FIN = ModelData.builder().with(ANIMATED, true).build();

    private GridFinBlockModel(BakedModel original) {
        super(original);
    }

    @SubscribeEvent
    public static void wrapGridFins(ModelEvent.ModifyBakingResult event) {
        var id = BlockSpaceProgram.GRID_FIN.getId();
        event.getModels().replaceAll((key, model) -> key.id().equals(id) && key.variant().startsWith("facing=")
                ? new GridFinBlockModel(model) : model);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return ModList.get().isLoaded("sable") && SableGridFinRenderer.isPlotBlock(pos) ? ANIMATED_FIN : data;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        return data.has(ANIMATED) ? List.of() : super.getQuads(state, side, random, data, renderType);
    }
}
