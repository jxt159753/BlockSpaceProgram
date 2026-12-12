package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.IrisHatchBlock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class IrisHatchModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> EDGES = new ModelProperty<>();
    private final List<List<BakedQuad>> frames;

    private IrisHatchModel(BakedModel model, List<List<BakedQuad>> frames) {
        super(model);
        this.frames = frames;
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var cache = new EnumMap<Direction.Axis, List<List<BakedQuad>>>(Direction.Axis.class);
        for (var state : BlockSpaceProgram.IRIS_HATCH.get().getStateDefinition().getPossibleStates()) {
            var axis = state.getValue(BlockStateProperties.AXIS);
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (key, model) -> new IrisHatchModel(model, cache.computeIfAbsent(axis,
                            direction -> frames(direction, model.getParticleIcon(ModelData.EMPTY)))));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var layout = IrisHatchBlock.layout(level, pos, state);
        int last = layout.size() - 1;
        int mask = (layout.column() == 0 ? 1 : 0) | (layout.column() == last ? 2 : 0)
                | (layout.row() == 0 ? 4 : 0) | (layout.row() == last ? 8 : 0);
        return data.derive().with(EDGES, mask).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType layer) {
        if (side != null) return List.of();
        var mask = data.get(EDGES);
        return frames.get(mask == null ? 15 : mask);
    }

    private static List<List<BakedQuad>> frames(Direction.Axis axis, TextureAtlasSprite sprite) {
        var frames = new ArrayList<List<BakedQuad>>(16);
        var bakery = new FaceBakery();
        int u = IrisHatchBlock.right(axis).getAxis().ordinal(), v = IrisHatchBlock.up(axis).getAxis().ordinal();
        for (int mask = 0; mask < 16; ++mask) {
            var quads = new ArrayList<BakedQuad>();
            for (int edge = 0; edge < 4; ++edge) {
                if ((mask & 1 << edge) == 0) continue;
                var from = new Vector3f();
                var to = new Vector3f(16);
                int across = edge < 2 ? u : v;
                if (edge < 2) {
                    if ((mask & 4) != 0) from.setComponent(v, 2);
                    if ((mask & 8) != 0) to.setComponent(v, 14);
                }
                if ((edge & 1) == 0) to.setComponent(across, 2);
                else from.setComponent(across, 14);
                for (var face : Direction.values()) {
                    boolean end = face.getAxis().ordinal() == (edge < 2 ? v : u);
                    boolean front = face.getAxis() == axis;
                    var uv = new BlockFaceUV(new float[]{0, front ? 0 : 4, end ? 4 : 16, front ? 16 : 10},
                            face.getAxis() == axis && across == u ? 90 : 0);
                    var element = new BlockElementFace(null, -1, "#frame", uv);
                    quads.add(bakery.bakeQuad(from, to, element, sprite, face, BlockModelRotation.X0_Y0, null, true));
                }
            }
            frames.add(List.copyOf(quads));
        }
        return List.copyOf(frames);
    }
}
