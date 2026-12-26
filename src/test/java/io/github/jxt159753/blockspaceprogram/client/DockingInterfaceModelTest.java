package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class DockingInterfaceModelTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void eachPortHasOneContinuousGoldSealEnclosingOneArea() throws IOException {
        String path = "/assets/blockspaceprogram/textures/block/docking_interface_";
        var single = ImageIO.read(getClass().getResource(path + "front.png"));
        var sheet = ImageIO.read(getClass().getResource(path + "links.png"));
        int tile = sheet.getWidth() / 4;
        for (int size = 1; size <= 5; size++) {
            for (boolean hollow : List.of(false, true)) {
                if (hollow && size < 3) continue;
                int width = tile * size;
                var gold = new HashSet<BlockPos>();
                var background = new HashSet<BlockPos>();
                for (int y = 0; y < width; y++) {
                    for (int x = 0; x < width; x++) {
                        int col = x / tile, row = y / tile;
                        int rgb = 0;
                        if (size == 1) {
                            rgb = single.getRGB(x, y);
                        } else if (occupied(col, row, size, hollow)) {
                            int mask = (occupied(col, row - 1, size, hollow) ? 1 : 0)
                                    | (occupied(col + 1, row, size, hollow) ? 2 : 0)
                                    | (occupied(col, row + 1, size, hollow) ? 4 : 0)
                                    | (occupied(col - 1, row, size, hollow) ? 8 : 0);
                            rgb = sheet.getRGB(mask % 4 * tile + x % tile, mask / 4 * tile + y % tile);
                        }
                        boolean isGold = (rgb >> 16 & 255) - (rgb & 255) > 80;
                        (isGold ? gold : background).add(new BlockPos(x, y, 0));
                    }
                }
                String shape = size + (hollow ? " hollow" : " solid");
                assertEquals(shape, 1, regions(gold));
                assertEquals(shape, 2, regions(background));
            }
        }
    }

    private static boolean occupied(int x, int y, int size, boolean hollow) {
        int edge = Math.min(Math.min(x, size - 1 - x), Math.min(y, size - 1 - y));
        return hollow ? edge == 0 : edge >= 0;
    }

    private static int regions(Set<BlockPos> pixels) {
        int count = 0;
        var pending = new ArrayDeque<BlockPos>();
        while (!pixels.isEmpty()) {
            count++;
            pending.add(pixels.iterator().next());
            while (!pending.isEmpty()) {
                var pixel = pending.removeFirst();
                if (pixels.remove(pixel)) {
                    pending.add(pixel.above());
                    pending.add(pixel.below());
                    pending.add(pixel.west());
                    pending.add(pixel.east());
                }
            }
        }
        return count;
    }

    @Test
    public void everyFaceUsesItsOwnTopRightBottomAndLeftNeighbors() {
        for (var facing : Direction.values()) {
            var up = switch (facing) {
                case UP -> Direction.SOUTH;
                case DOWN -> Direction.NORTH;
                default -> Direction.UP;
            };
            var right = facing.getAxis().isVertical() ? Direction.WEST : facing.getCounterClockWise();
            var edges = List.of(up, right, up.getOpposite(), right.getOpposite());
            var state = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, facing);
            var original = List.of(new BakedQuad(new int[0], -1, facing, null, true));
            var cube = new SimpleBakedModel(List.of(), Map.of(facing, original, up, original),
                    false, false, false, null, ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY);
            var tiles = new ArrayList<List<BakedQuad>>();
            for (int i = 0; i < 16; i++) {
                tiles.add(List.of(new BakedQuad(new int[0], -1, facing, null, true)));
            }
            var model = new DockingInterfaceModel(cube, facing, tiles);
            var random = RandomSource.create(0);
            var pos = new BlockPos(15, 15, 15);
            for (int mask = 0; mask < 16; mask++) {
                var blocks = new ArrayList<HullBlock>();
                blocks.add(new HullBlock(pos, state));
                blocks.add(new HullBlock(pos.relative(facing), state));
                blocks.add(new HullBlock(pos.relative(facing.getOpposite()), state));
                blocks.add(new HullBlock(pos.relative(up).relative(right), state));
                for (int i = 0; i < 4; i++) {
                    var other = i % 2 == 0 ? state.setValue(BlockStateProperties.FACING, facing.getOpposite())
                            : Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, facing);
                    blocks.add(new HullBlock(pos.relative(edges.get(i)), (mask & (1 << i)) != 0 ? state : other));
                }
                var data = model.getModelData(new PartBlockView(blocks, 0, 32), pos, state, ModelData.EMPTY);
                assertSame(facing + " mask " + mask, mask == 0 ? original : tiles.get(mask),
                        model.getQuads(state, facing, random, data, null));
                assertSame(original, model.getQuads(state, up, random, data, null));
                assertSame(original, model.getQuads(state, facing, random, ModelData.EMPTY, null));
            }
        }
    }
}
