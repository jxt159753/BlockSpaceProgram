package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.NozzleSquare;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertSame;

public class ModularNozzleModelTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void eastAndWestUseThePhysicalNozzlePlane() {
        var fallback = new SimpleBakedModel(List.of(), Map.of(), false, false, false, null,
                ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY);
        var nozzleBlock = Blocks.OBSERVER;
        var chamberBlock = Blocks.DISPENSER;
        for (var facing : List.of(Direction.EAST, Direction.WEST)) {
            var across = facing == Direction.EAST ? Direction.SOUTH : Direction.NORTH;
            var state = nozzleBlock.defaultBlockState().setValue(BlockStateProperties.FACING, facing);
            var chamber = chamberBlock.defaultBlockState().setValue(BlockStateProperties.FACING, facing);
            var pieces = new HashMap<NozzleSquare, List<BakedQuad>>();
            var blocks = new ArrayList<BakedPart.StructureBlock>();
            for (int column = 0; column < 2; column++) {
                for (int row = 0; row < 2; row++) {
                    var pos = BlockPos.ZERO.relative(across, column).below(row);
                    blocks.add(new BakedPart.StructureBlock(pos, state));
                    blocks.add(new BakedPart.StructureBlock(pos.relative(facing.getOpposite()), chamber));
                    pieces.put(new NozzleSquare(2, column, row),
                            List.of(new BakedQuad(new int[0], -1, facing, null, false)));
                }
            }
            var view = new PartBlockView(blocks, -1, 2);
            Predicate<BlockState> alignedChamber = block -> block.is(chamberBlock)
                    && block.getValue(BlockStateProperties.FACING) == facing;
            var model = new ModularNozzleModel(fallback, facing, pieces, false, nozzleBlock, alignedChamber);
            var head = new ModularNozzleModel(fallback, facing, pieces, true, nozzleBlock, alignedChamber);
            var random = RandomSource.create(0);
            for (int column = 0; column < 2; column++) {
                for (int row = 0; row < 2; row++) {
                    var pos = BlockPos.ZERO.relative(across, column).below(row);
                    var data = model.getModelData(view, pos, state, ModelData.EMPTY);
                    assertSame(facing + " at " + pos, pieces.get(new NozzleSquare(2, column, row)),
                            model.getQuads(state, null, random, data, null));
                    var behind = pos.relative(facing.getOpposite());
                    var headData = head.getModelData(view, behind, chamber, ModelData.EMPTY);
                    assertSame(facing + " at " + behind, pieces.get(new NozzleSquare(2, column, row)),
                            head.getQuads(chamber, null, random, headData, null));
                }
            }
            blocks.removeLast();
            var invalid = new PartBlockView(blocks, -1, 2);
            assertSame(ModelData.EMPTY, model.getModelData(invalid, BlockPos.ZERO, state, ModelData.EMPTY));
            var behind = BlockPos.ZERO.relative(facing.getOpposite());
            assertSame(ModelData.EMPTY, head.getModelData(invalid, behind, chamber, ModelData.EMPTY));
        }
    }
}
