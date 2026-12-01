package io.github.jxt159753.blockspaceprogram.collision;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Trials use whole-grid colliders selected by their centre, or mass samples in air. */
public final class ProceduralCollision {
    private static final BlockPos FULL = new BlockPos(4, 4, 4);

    private ProceduralCollision() {}

    public static Map<BlockPos, Cell> cells(BakedPart part, BlockPos quarters, OctahedralGroup rotation) {
        var shape = part.procedural().orElseThrow();
        var samples = new LinkedHashMap<BlockPos, Double>();
        if (shape.kind() == ProceduralPart.Kind.TANK) {
            var box = ShipCollisionLayout.PartBox.fromPart(part, quarters, rotation);
            var origin = Vec3.atLowerCornerOf(quarters).scale(0.25);
            var x = axis(rotation, Direction.EAST);
            var y = axis(rotation, Direction.UP);
            var z = axis(rotation, Direction.SOUTH);
            for (var cell : box.coveredCells()) {
                var offset = Vec3.atCenterOf(cell).subtract(origin);
                double height = offset.dot(y);
                double radius = shape.profile().radiusAt(height);
                double dx = offset.dot(x) - shape.center();
                double dz = offset.dot(z) - shape.center();
                if (radius > 0 && height < shape.profile().height() && dx * dx + dz * dz <= radius * radius) {
                    samples.put(cell.immutable(), 1.0);
                }
            }
        } else {
            // Use the sampled sheet, not the empty volume enclosed by the two halves.
            sheetSamples(shape, quarters, rotation).forEach((cell, weight) -> samples.put(cell, weight));
        }
        double total = samples.values().stream().mapToDouble(Double::doubleValue).sum();
        var cells = new LinkedHashMap<BlockPos, Cell>();
        samples.forEach((pos, weight) -> cells.put(pos, new Cell(BlockPos.ZERO, FULL, weight / total)));
        return cells;
    }

    /** Map the surface samples to the nearest block centres and normalize their mass. */
    public static Map<BlockPos, Double> massFractions(BakedPart part, BlockPos quarters, OctahedralGroup rotation) {
        var shape = part.procedural().orElseThrow();
        if (!shape.isCover()) {
            var cells = cells(part, quarters, rotation);
            if (!cells.isEmpty()) {
                var fractions = new LinkedHashMap<BlockPos, Double>();
                cells.forEach((cell, collider) -> fractions.put(cell, collider.mass()));
                return fractions;
            }
        }
        var samples = sheetSamples(shape, quarters, rotation);
        double total = samples.values().stream().mapToDouble(Double::doubleValue).sum();
        samples.replaceAll((cell, weight) -> weight / total);
        return samples;
    }

    private static Map<BlockPos, Double> sheetSamples(ProceduralPart shape, BlockPos quarters, OctahedralGroup rotation) {
        var samples = new LinkedHashMap<BlockPos, Double>();
        var origin = Vec3.atLowerCornerOf(quarters).scale(0.25);
        var x = axis(rotation, Direction.EAST);
        var y = axis(rotation, Direction.UP);
        var z = axis(rotation, Direction.SOUTH);
        for (var sample : shape.samples()) {
            var point = shape.point(sample.position());
            var world = origin.add(x.scale(point.x)).add(y.scale(point.y)).add(z.scale(point.z));
            samples.merge(BlockPos.containing(world), sample.weight(), Double::sum);
        }
        return samples;
    }

    private static Vec3 axis(OctahedralGroup rotation, Direction direction) {
        return Vec3.atLowerCornerOf(rotation.rotate(direction).getNormal());
    }
}