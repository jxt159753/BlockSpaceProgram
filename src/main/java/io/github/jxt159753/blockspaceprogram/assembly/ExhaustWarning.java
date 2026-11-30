package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.RcsQuadBlock;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Checks one scaled block along the axis from each baked outlet. */
final class ExhaustWarning {
    static final String MESSAGE = "exhaust_blocked";
    private static final double EDGE_TOLERANCE = 1e-7;

    private ExhaustWarning() {}

    static boolean blocked(ShipDesign design, int firstPlaced) {
        var nodes = design.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            if (node.part() == null) {
                continue;
            }
            for (AABB ray : rays(node.part(), node.pose().position(), node.pose().rotation())) {
                for (int j = i < firstPlaced ? firstPlaced : 0; j < nodes.size(); j++) {
                    var other = nodes.get(j);
                    if (i != j && other.part() != null && ray.intersects(other.bounds())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean blockedHull(ShipDesign design, Set<BlockPos> hullBlocks, BlockPos origin) {
        for (var node : design.nodes()) {
            if (node.hull() == null) {
                continue;
            }
            var hullOrigin = origin.offset(node.hullOrigin());
            for (var engine : node.engines()) {
                var outlet = engine.outlet();
                var front = BlockPos.containing(outlet.point().relative(outlet.exhaust(), 0.5));
                if (hullBlocks.contains(hullOrigin.offset(front))) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean blocked(PlacedPartEntity placed) {
        AABB bounds = placed.getBoundingBox();
        var outgoing = rays(placed.part(), placed.position(), placed.rotation());
        // An outlet is inside its part's bounds and extends at most a single full-scale block.
        var neighbors = placed.level().getEntitiesOfClass(PlacedPartEntity.class, bounds.inflate(1 + EDGE_TOLERANCE),
                other -> other != placed && other.isPickable());
        var wrapping = WorldWrapping.in(placed.level());
        for (var other : neighbors) {
            var otherBounds = wrapping.nearestCopy(bounds.getCenter(), other.getBoundingBox());
            var otherOrigin = wrapping.nearestCopy(placed.position(), other.position());
            if (outgoing.stream().anyMatch(ray -> ray.intersects(otherBounds))
                    || rays(other.part(), otherOrigin, other.rotation()).stream().anyMatch(bounds::intersects)) {
                return true;
            }
        }
        return false;
    }

    private static List<AABB> rays(BakedPart part, Vec3 origin, OctahedralGroup rotation) {
        var outlets = part.engines().stream().map(PartEngine::outlet);
        if (!part.rcs().isEmpty()) {
            var quadPositions = part.blocks().stream()
                    .filter(block -> block.state().getBlock() instanceof RcsQuadBlock)
                    .map(BakedPart.StructureBlock::pos).collect(Collectors.toSet());
            // Quad outlets are at face centers, half a block from their source block's center.
            outlets = Stream.concat(outlets, part.rcs().stream().map(PartRcsThruster::outlet)
                    .filter(outlet -> quadPositions.contains(BlockPos.containing(outlet.point().relative(outlet.exhaust(), -0.5)))));
        }
        return outlets.map(outlet -> {
            var exhaust = rotation.rotate(outlet.exhaust());
            Vec3 start = origin.add(PartPose.rotate(rotation, part.modelToLocal(outlet.point())));
            Vec3 end = start.relative(exhaust, part.scale());
            // Widen across the axis so a shared edge can still obstruct the outlet.
            return new AABB(start, end).inflate(exhaust.getStepX() == 0 ? EDGE_TOLERANCE : 0,
                    exhaust.getStepY() == 0 ? EDGE_TOLERANCE : 0, exhaust.getStepZ() == 0 ? EDGE_TOLERANCE : 0);
        }).toList();
    }
}
