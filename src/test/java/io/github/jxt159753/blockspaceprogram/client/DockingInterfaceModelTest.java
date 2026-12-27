package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import java.io.IOException;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DockingInterfaceModelTest {
    private static DockingInterfaceBlock port;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        blocks.unfreeze();
        try {
            port = Registry.register(blocks, "bsp_test:seal_port", new DockingInterfaceBlock(BlockBehaviour.Properties.of()));
        } finally {
            blocks.freeze();
        }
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
            var right = facing.getAxis() == Direction.Axis.X ? Direction.UP : Direction.EAST;
            var up = facing.getAxis() == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
            var edges = List.of(up, right, up.getOpposite(), right.getOpposite());
            var state = port.defaultBlockState().setValue(BlockStateProperties.FACING, facing);
            var pos = new BlockPos(15, 15, 15);
            for (int mask = 0; mask < 16; mask++) {
                var blocks = new ArrayList<HullBlock>();
                blocks.add(new HullBlock(pos, state));
                blocks.add(new HullBlock(pos.relative(facing), state));
                blocks.add(new HullBlock(pos.relative(facing.getOpposite()), state));
                blocks.add(new HullBlock(pos.relative(up).relative(right), state));
                for (int i = 0; i < 4; i++) {
                    var other = i % 2 == 0 ? state.setValue(BlockStateProperties.FACING, facing.getOpposite())
                            : state.setValue(DockingInterfaceBlock.MODE, DockingInterfaceBlock.Mode.CLOSED);
                    blocks.add(new HullBlock(pos.relative(edges.get(i)), (mask & (1 << i)) != 0 ? state : other));
                }
                var view = new PartBlockView(blocks, 0, 32);
                int connections = DockingInterfaceModel.connections(view, pos, facing);
                int actual = DockingInterfaceModel.sealTile(connections);
                assertEquals(facing + " mask " + mask, mask, actual);
                var profile = new DockingInterfaceModel.Profile(facing, connections, false, null);
                var center = profile.point(0, 0).seal(actual);
                assertEquals(actual % 4, (int) (4 * center.u()));
                assertEquals(actual / 4, (int) (4 * (1 - center.v())));
                for (var edge : edges) {
                    var offset = edge.getNormal();
                    double x = Vec3.atLowerCornerOf(right.getNormal()).dot(Vec3.atLowerCornerOf(offset)) * 0.5;
                    double y = Vec3.atLowerCornerOf(up.getNormal()).dot(Vec3.atLowerCornerOf(offset)) * 0.5;
                    var delta = profile.point(x, y).front().subtract(center.front());
                    assertEquals(Vec3.atLowerCornerOf(offset).scale(0.5), delta);
                }
            }
        }
    }
}
