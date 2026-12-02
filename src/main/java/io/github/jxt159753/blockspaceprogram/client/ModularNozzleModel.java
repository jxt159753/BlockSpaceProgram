package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ChamberSquare;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NozzleSquare;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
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
import net.minecraft.world.level.block.Block;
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
    private static final Map<NozzleSquare, ModelResourceLocation> NOZZLE_MODELS = pieceModels("nozzle", 1);
    private static final Map<NozzleSquare, ModelResourceLocation> CHAMBER_MODELS = pieceModels("head", 2);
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
    private final boolean chamber;
    private final Block nozzleBlock;
    private final Predicate<BlockState> alignedChamber;

    ModularNozzleModel(BakedModel original, Direction facing, Map<NozzleSquare, List<BakedQuad>> pieces,
            boolean chamber, Block nozzleBlock, Predicate<BlockState> alignedChamber) {
        super(original);
        this.facing = facing;
        // Use the same transform as the mesh for the local axes, including combined X/Y rotations.
        var matrix = ROTATIONS.get(facing).getRotation().getMatrix();
        this.east = Direction.rotate(matrix, Direction.EAST);
        this.south = Direction.rotate(matrix, Direction.SOUTH);
        this.pieces = pieces;
        this.chamber = chamber;
        this.nozzleBlock = nozzleBlock;
        this.alignedChamber = alignedChamber;
    }

    @SubscribeEvent
    public static void registerPieces(ModelEvent.RegisterAdditional event) {
        NOZZLE_MODELS.values().forEach(event::register);
        CHAMBER_MODELS.values().forEach(event::register);
    }

    @SubscribeEvent
    public static void wrapModels(ModelEvent.ModifyBakingResult event) {
        var allModels = event.getModels();
        wrap(allModels, BlockSpaceProgram.NOZZLE_SEGMENT.get(), NOZZLE_MODELS, false);
        wrap(allModels, BlockSpaceProgram.COMBUSTION_CHAMBER.get(), CHAMBER_MODELS, true);
    }

    private static void wrap(Map<ModelResourceLocation, BakedModel> allModels, Block block,
            Map<NozzleSquare, ModelResourceLocation> models, boolean chamber) {
        var pieces = new EnumMap<Direction, Map<NozzleSquare, List<BakedQuad>>>(Direction.class);
        ROTATIONS.forEach((direction, rotation) -> {
            var variants = new HashMap<NozzleSquare, List<BakedQuad>>();
            models.forEach((piece, id) -> variants.put(piece, rotate(allModels.get(id), rotation)));
            pieces.put(direction, variants);
        });
        for (var state : block.getStateDefinition().getPossibleStates()) {
            var key = BlockModelShaper.stateToModelLocation(state);
            var facing = state.getValue(BlockStateProperties.FACING);
            allModels.computeIfPresent(key, (id, original) -> new ModularNozzleModel(original, facing,
                    pieces.get(facing), chamber, BlockSpaceProgram.NOZZLE_SEGMENT.get(),
                    behind -> ModularEngines.isAlignedChamber(behind, facing)));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        BlockPos nozzlePos = chamber ? pos.relative(facing) : pos;
        BlockState nozzle = chamber ? level.getBlockState(nozzlePos) : state;
        if (!nozzle.is(nozzleBlock) || nozzle.getValue(BlockStateProperties.FACING) != facing) {
            return originalModel.getModelData(level, pos, state, data);
        }
        var piece = squareAt(level, nozzlePos, nozzle);
        if (piece == null) {
            return originalModel.getModelData(level, pos, state, data);
        }
        var back = nozzlePos.relative(facing.getOpposite());
        var cursor = new BlockPos.MutableBlockPos();
        int chamberSide = ChamberSquare.sideLength(piece.size(), cell -> {
            int x = cell % piece.size() - piece.column();
            int z = cell / piece.size() - piece.row();
            var behind = level.getBlockState(cursor.set(back).move(east, x).move(south, z));
            return alignedChamber.test(behind) ? behind.getBlock() : null;
        });
        if (chamber ? chamberSide < 2 : chamberSide <= 0) {
            return originalModel.getModelData(level, pos, state, data);
        }
        return data.derive().with(CURVED_QUADS, pieces.get(piece)).build();
    }

    private @Nullable NozzleSquare squareAt(BlockAndTintGetter level, BlockPos pos, BlockState nozzle) {
        var cursor = new BlockPos.MutableBlockPos();
        return NozzleSquare.find((x, z, side) -> {
            int nextX = x + side.dx;
            int nextZ = z + side.dz;
            if (NozzleSquare.inRange(nextX, nextZ)) {
                var neighbor = level.getBlockState(cursor.set(pos).move(east, nextX).move(south, nextZ));
                return neighbor.is(nozzle.getBlock()) && neighbor.getValue(BlockStateProperties.FACING) == facing;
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

    private static Map<NozzleSquare, ModelResourceLocation> pieceModels(String prefix, int firstSize) {
        var models = new HashMap<NozzleSquare, ModelResourceLocation>();
        for (int size = firstSize; size <= NozzleSquare.MAX_SIDE; size++) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
                            "block/engine_bells/" + prefix + "_" + size + "_" + x + "_" + z);
                    models.put(new NozzleSquare(size, x, z), ModelResourceLocation.standalone(id));
                }
            }
        }
        return Map.copyOf(models);
    }
}
