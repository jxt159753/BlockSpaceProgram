package io.github.jxt159753.blockspaceprogram.collision;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.PartBox;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Whole-block tank colliders and their shares of dry mass and propellant. */
final class ProceduralCollision {
    private static final BlockPos FULL = new BlockPos(4, 4, 4);

    private ProceduralCollision() {}

    static Map<BlockPos, Cell> rasterize(ProceduralTank tank, PartBox box, BlockPos quarters, OctahedralGroup rotation) {
        var origin = Vec3.atLowerCornerOf(quarters).scale(0.25);
        var axis = Vec3.atLowerCornerOf(rotation.rotate(Direction.UP).getNormal());
        var base = origin.add(Vec3.atLowerCornerOf(rotation.rotate(Direction.EAST).getNormal()).scale(tank.axis()))
                .add(Vec3.atLowerCornerOf(rotation.rotate(Direction.SOUTH).getNormal()).scale(tank.axis()));
        double length = tank.profile().height();
        var cells = new LinkedHashMap<BlockPos, Cell>();
        var full = new Cell(BlockPos.ZERO, FULL, 1);
        for (BlockPos cell : box.coveredCells()) {
            Vec3 offset = Vec3.atCenterOf(cell).subtract(base);
            double height = offset.dot(axis);
            if (height >= 0 && height < length) {
                double radius = tank.profile().radiusAt(height);
                if (offset.lengthSqr() - height * height <= radius * radius) {
                    cells.put(cell.immutable(), full);
                }
            }
        }
        if (cells.isEmpty()) {
            // With no centres inside the tank, fill the cells along its axis. Stay inside both end faces.
            BlockPos first = BlockPos.containing(base.add(axis.scale(0.125)));
            BlockPos last = BlockPos.containing(base.add(axis.scale(length - 0.125)));
            for (BlockPos cell : BlockPos.betweenClosed(first, last)) {
                cells.put(cell.immutable(), full);
            }
        }
        var share = new Cell(BlockPos.ZERO, FULL, 1.0 / cells.size());
        cells.replaceAll((pos, cell) -> share);
        return cells;
    }
}
