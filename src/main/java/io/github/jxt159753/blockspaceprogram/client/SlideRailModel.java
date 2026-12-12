package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.SlideRailBlock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Two neighbor bits select the visible stops at chunk compilation time. Only the axis is a block state. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class SlideRailModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> CONNECTED = new ModelProperty<>();
    private final Direction top;
    private final List<Map<Direction, List<BakedQuad>>> tracks = new ArrayList<>(4);

    private SlideRailModel(BakedModel model, Direction.Axis axis, ModelEvent.ModifyBakingResult event) {
        super(model);
        var rotation = switch (axis) {
            case X -> BlockModelRotation.X90_Y90;
            case Y -> BlockModelRotation.X0_Y0;
            case Z -> BlockModelRotation.X90_Y0;
        };
        top = Direction.rotate(rotation.getRotation().getMatrix(), Direction.UP);
        var bakery = new FaceBakery();
        for (int mask = 0; mask < 4; mask++) {
            var texture = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/slide_rail_" + mask);
            var sprite = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS, texture));
            var sides = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
            for (var face : Direction.Plane.HORIZONTAL) {
                var uv = new BlockFaceUV(new float[]{0, 0, 16, 16}, 0);
                var element = new BlockElementFace(face, -1, "#side", uv);
                var quad = bakery.bakeQuad(new Vector3f(), new Vector3f(16), element, sprite, face, rotation, null, true);
                sides.put(quad.getDirection(), List.of(quad));
            }
            tracks.add(sides);
        }
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        for (var state : BlockSpaceProgram.SLIDE_RAIL.get().getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (key, model) -> new SlideRailModel(model, state.getValue(SlideRailBlock.AXIS), event));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        int mask = SlideRailBlock.aligned(level.getBlockState(pos.relative(top)), top.getAxis()) ? 1 : 0;
        if (SlideRailBlock.aligned(level.getBlockState(pos.relative(top.getOpposite())), top.getAxis())) {
            mask |= 2;
        }
        return data.derive().with(CONNECTED, mask).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType layer) {
        var mask = data.get(CONNECTED);
        if (mask != null && side != null && side.getAxis() != top.getAxis()) {
            return tracks.get(mask).get(side);
        }
        return super.getQuads(state, side, random, data, layer);
    }
}
