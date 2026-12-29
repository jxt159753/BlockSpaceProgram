package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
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

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class LandingLegModel extends BakedModelWrapper<BakedModel> {
    private static final ResourceLocation STOWED = ResourceLocation.fromNamespaceAndPath(
            BlockSpaceProgram.MOD_ID, "block/landing_leg_stowed");
    private static final ModelProperty<Boolean> ANIMATED = new ModelProperty<>();
    static final ModelData ANIMATED_LEG = ModelData.builder().with(ANIMATED, true).build();

    private LandingLegModel(BakedModel original) {
        super(original);
    }

    @SubscribeEvent
    public static void wrapSideMounts(ModelEvent.ModifyBakingResult event) {
        var ids = Set.of(BlockSpaceProgram.LANDING_LEG.getId(), BlockSpaceProgram.HEAVY_LANDING_LEG.getId());
        event.getModels().replaceAll((key, model) -> ids.contains(key.id())
                && !key.variant().equals("facing=down") && key.variant().startsWith("facing=")
                ? new LandingLegModel(model) : model);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (ModList.get().isLoaded("sable") && SableLandingLegRenderer.isPlotBlock(pos)) {
            return ANIMATED_LEG;
        }
        return data;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType renderType) {
        var quads = super.getQuads(state, side, random, data, renderType);
        return data.has(ANIMATED) ? quads.stream().filter(quad -> !quad.getSprite().contents().name().equals(STOWED)).toList()
                : quads;
    }
}
