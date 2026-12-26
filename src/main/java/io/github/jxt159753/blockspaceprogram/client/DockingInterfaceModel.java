package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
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

/** A continuous seal on the marked face. Assembly still validates the whole port. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class DockingInterfaceModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> CONNECTIONS = new ModelProperty<>();
    private final Direction facing;
    private final Direction[] edges;
    private final List<List<BakedQuad>> fronts;

    DockingInterfaceModel(BakedModel original, Direction facing, List<List<BakedQuad>> fronts) {
        super(original);
        this.facing = facing;
        this.fronts = fronts;
        // Top, right, bottom, left as seen from outside. The north face's right edge is west.
        var matrix = rotation(facing).getRotation().getMatrix();
        var top = Direction.rotate(matrix, Direction.UP);
        var right = Direction.rotate(matrix, Direction.WEST);
        edges = new Direction[] {top, right, top.getOpposite(), right.getOpposite()};
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/docking_interface_links");
        var sprite = event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS, id));
        for (var state : BlockSpaceProgram.DOCKING_INTERFACE.get().getStateDefinition().getPossibleStates()) {
            var facing = state.getValue(BlockStateProperties.FACING);
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (key, original) -> new DockingInterfaceModel(original, facing, bakeFronts(sprite, rotation(facing))));
        }
    }

    private static BlockModelRotation rotation(Direction facing) {
        return switch (facing) {
            case NORTH -> BlockModelRotation.X0_Y0;
            case EAST -> BlockModelRotation.X0_Y90;
            case SOUTH -> BlockModelRotation.X0_Y180;
            case WEST -> BlockModelRotation.X0_Y270;
            case UP -> BlockModelRotation.X270_Y0;
            case DOWN -> BlockModelRotation.X90_Y0;
        };
    }

    private static List<List<BakedQuad>> bakeFronts(TextureAtlasSprite sprite, BlockModelRotation rotation) {
        var bakery = new FaceBakery();
        var fronts = new ArrayList<List<BakedQuad>>(16);
        // The 4 x 4 sheet is indexed by the four edge bits. Bake once per resource reload.
        for (int mask = 0; mask < 16; mask++) {
            int u = (mask % 4) * 4;
            int v = (mask / 4) * 4;
            var uv = new BlockFaceUV(new float[] {u, v, u + 4, v + 4}, 0);
            var face = new BlockElementFace(Direction.NORTH, -1, "#front", uv);
            fronts.add(List.of(bakery.bakeQuad(new Vector3f(), new Vector3f(16), face, sprite,
                    Direction.NORTH, rotation, null, true)));
        }
        return List.copyOf(fronts);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        int mask = 0;
        for (int i = 0; i < edges.length; i++) {
            var neighbor = level.getBlockState(pos.relative(edges[i]));
            if (neighbor.is(state.getBlock()) && neighbor.getValue(BlockStateProperties.FACING) == facing) {
                mask |= 1 << i;
            }
        }
        var base = originalModel.getModelData(level, pos, state, data);
        return mask == 0 ? base : base.derive().with(CONNECTIONS, mask).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType layer) {
        var mask = data.get(CONNECTIONS);
        return side == facing && mask != null ? fronts.get(mask)
                : originalModel.getQuads(state, side, random, data, layer);
    }
}
