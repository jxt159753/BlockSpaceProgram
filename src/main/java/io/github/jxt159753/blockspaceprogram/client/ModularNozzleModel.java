package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.NozzleSquare;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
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
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ModularNozzleModel extends BakedModelWrapper<BakedModel> {
    private static final Map<NozzleSquare, ModelResourceLocation> PIECE_MODELS = pieceModels();
    // Match the blockstate rotations so the lateral axes follow the existing connection flags.
    private static final Map<Direction, BlockModelRotation> ROTATIONS = Map.of(
            Direction.DOWN, BlockModelRotation.X0_Y0, Direction.UP, BlockModelRotation.X180_Y0,
            Direction.NORTH, BlockModelRotation.X270_Y0, Direction.EAST, BlockModelRotation.X270_Y90,
            Direction.SOUTH, BlockModelRotation.X270_Y180, Direction.WEST, BlockModelRotation.X270_Y270);
    private static final ModelProperty<List<BakedQuad>> CURVED_QUADS = new ModelProperty<>();

    private final Direction facing;
    private final Direction east;
    private final Direction south;
    private final Map<NozzleSquare, List<BakedQuad>> pieces;

    ModularNozzleModel(BakedModel original, Direction facing, Map<NozzleSquare, List<BakedQuad>> pieces) {
        super(original);
        this.facing = facing;
        // Use the same transform as the mesh for the local axes, including combined X/Y rotations.
        var matrix = ROTATIONS.get(facing).getRotation().getMatrix();
        this.east = Direction.rotate(matrix, Direction.EAST);
        this.south = Direction.rotate(matrix, Direction.SOUTH);
        this.pieces = pieces;
    }

    @SubscribeEvent
    public static void registerPieces(ModelEvent.RegisterAdditional event) {
        PIECE_MODELS.values().forEach(event::register);
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var allModels = event.getModels();
        var pieces = new EnumMap<Direction, Map<NozzleSquare, List<BakedQuad>>>(Direction.class);
        ROTATIONS.forEach((direction, rotation) -> {
            var variants = new HashMap<NozzleSquare, List<BakedQuad>>();
            PIECE_MODELS.forEach((piece, id) -> variants.put(piece, rotate(allModels.get(id), rotation)));
            pieces.put(direction, variants);
        });
        for (var state : BlockSpaceProgram.NOZZLE_SEGMENT.get().getStateDefinition().getPossibleStates()) {
            var key = BlockModelShaper.stateToModelLocation(state);
            var facing = state.getValue(BlockStateProperties.FACING);
            allModels.computeIfPresent(key, (id, original) -> new ModularNozzleModel(original, facing, pieces.get(facing)));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var cursor = new BlockPos.MutableBlockPos();
        var piece = NozzleSquare.find((x, z, side) -> {
            int nextX = x + side.dx;
            int nextZ = z + side.dz;
            if (NozzleSquare.inRange(nextX, nextZ)) {
                var neighbor = level.getBlockState(cursor.set(pos).move(east, nextX).move(south, nextZ));
                return neighbor.is(state.getBlock()) && neighbor.getValue(BlockStateProperties.FACING) == facing;
            }
            // The far edge's connection flags detect extensions beyond the two-block sample.
            var edge = level.getBlockState(cursor.set(pos).move(east, x).move(south, z));
            return edge.getValue(switch (side) {
                case NORTH -> BlockStateProperties.NORTH;
                case EAST -> BlockStateProperties.EAST;
                case SOUTH -> BlockStateProperties.SOUTH;
                case WEST -> BlockStateProperties.WEST;
            });
        });
        return piece == null ? originalModel.getModelData(level, pos, state, data)
                : data.derive().with(CURVED_QUADS, pieces.get(piece)).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
            ModelData data, @Nullable RenderType layer) {
        var quads = data.get(CURVED_QUADS);
        if (quads == null) {
            return originalModel.getQuads(state, side, random, data, layer);
        }
        return side == null ? quads : List.of();
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType layer) {
        return data.has(CURVED_QUADS) ? TriState.FALSE : super.useAmbientOcclusion(state, data, layer);
    }

    private static List<BakedQuad> rotate(BakedModel model, BlockModelRotation rotation) {
        var quads = model.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null);
        if (rotation == BlockModelRotation.X0_Y0) {
            return quads;
        }
        var modelRotation = rotation.getRotation();
        var matrix = modelRotation.getMatrix();
        var transform = QuadTransformers.applying(modelRotation.blockCenterToCorner());
        var rotated = new ArrayList<BakedQuad>(quads.size());
        for (var quad : quads) {
            Direction face = Direction.rotate(matrix, quad.getDirection());
            var copy = new BakedQuad(quad.getVertices().clone(), quad.getTintIndex(), face, quad.getSprite(), quad.isShade(),
                    quad.hasAmbientOcclusion());
            transform.processInPlace(copy);
            rotated.add(copy);
        }
        return List.copyOf(rotated);
    }

    private static Map<NozzleSquare, ModelResourceLocation> pieceModels() {
        var models = new HashMap<NozzleSquare, ModelResourceLocation>();
        for (int size = 1; size <= NozzleSquare.MAX_SIDE; size++) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
                            "block/engine_bells/nozzle_" + size + "_" + x + "_" + z);
                    models.put(new NozzleSquare(size, x, z), ModelResourceLocation.standalone(id));
                }
            }
        }
        return Map.copyOf(models);
    }
}
