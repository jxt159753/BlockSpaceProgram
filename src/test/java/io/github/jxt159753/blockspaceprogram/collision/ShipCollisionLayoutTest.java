package io.github.jxt159753.blockspaceprogram.collision;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class ShipCollisionLayoutTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void fillsEveryCellOfATemplateBoxAndPreservesItsMass() {
        var part = PartFixtures.box(new BlockPos(2, 1, 2));
        var cells = ShipCollisionLayout.rasterize(part, BlockPos.ZERO, OctahedralGroup.IDENTITY);
        var full = new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 0.25);
        assertEquals(Map.of(BlockPos.ZERO, full, BlockPos.ZERO.east(), full,
                BlockPos.ZERO.south(), full, BlockPos.ZERO.east().south(), full), cells);
        var ship = new HashMap<BlockPos, Cell>();
        ShipCollisionLayout.addPart(ship, cells, part.properties().mass());
        assertEquals(part.properties().mass(), ship.values().stream().mapToDouble(Cell::mass).sum(), 1e-9);
    }

    @Test
    public void clipsRotatedTemplateBoxAtQuarterBlockOffsets() {
        var halfTurn = Arrays.stream(OctahedralGroup.values()).filter(rotation -> ShipCollisionLayout.isRotation(rotation)
                && rotation.rotate(Direction.EAST) == Direction.WEST && rotation.rotate(Direction.UP) == Direction.UP)
                .findFirst().orElseThrow();
        var part = PartFixtures.box(new BlockPos(1, 1, 1));
        var cells = ShipCollisionLayout.rasterize(part, new BlockPos(1, 0, 2), halfTurn);
        assertEquals(Map.of(
                new BlockPos(-1, 0, -1), new Cell(new BlockPos(1, 0, 2), new BlockPos(4, 4, 4), 0.375),
                new BlockPos(-1, 0, 0), new Cell(new BlockPos(1, 0, 0), new BlockPos(4, 4, 2), 0.375),
                new BlockPos(0, 0, -1), new Cell(new BlockPos(0, 0, 2), new BlockPos(1, 4, 4), 0.125),
                BlockPos.ZERO, new Cell(BlockPos.ZERO, new BlockPos(1, 4, 2), 0.125)), cells);
    }

    @Test
    public void proceduralTankUsesTwentyWholeCellsWithEqualMass() {
        var shape = ProceduralTank.create(10, 10, 16, DyeColor.WHITE);
        var material = ShellMaterial.get(ShellMaterial.Kind.TANK);
        var part = shape.bake(material);
        var cells = ShipCollisionLayout.rasterize(part, new BlockPos(1, 0, 1), OctahedralGroup.IDENTITY);
        assertEquals(20, cells.size());
        assertFalse(cells.containsKey(BlockPos.ZERO));
        for (var cell : cells.values()) {
            assertEquals(new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 0.05), cell);
        }
    }

    @Test
    public void slimRotatedTankFallsBackToTheWholeAxis() {
        var rotation = Arrays.stream(OctahedralGroup.values()).filter(axis -> ShipCollisionLayout.isRotation(axis)
                && axis.rotate(Direction.UP) == Direction.EAST && axis.rotate(Direction.EAST) == Direction.DOWN)
                .findFirst().orElseThrow();
        var shape = ProceduralTank.create(2, 2, 64, DyeColor.WHITE);
        var material = ShellMaterial.get(ShellMaterial.Kind.TANK);
        var part = shape.bake(material);
        var cells = ShipCollisionLayout.rasterize(part, new BlockPos(0, 1, 3), rotation);
        assertEquals(16, cells.size());
        for (int x = 0; x < 16; x++) {
            assertEquals(new Cell(BlockPos.ZERO, new BlockPos(4, 4, 4), 1.0 / 16), cells.get(new BlockPos(x, 0, 1)));
        }
    }
}
