package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Side;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.ProfileProjection;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Builds a flight-local snapshot from the currently loaded block data. */
final class ShipAerodynamics {
    private ShipAerodynamics() {}

    static AeroProjection project(ShipDesign design, IntPredicate ignoredNodes) {
        var grid = new Grid();
        Grid hull = null;
        for (int index = 0; index < design.nodes().size(); index++) {
            if (ignoredNodes.test(index)) {
                continue;
            }
            var node = design.nodes().get(index);
            if (node.shell() != null) {
                addProfile(grid, node, index, node.shell().mesh(), 0, node.shell().dragCoefficient());
                continue;
            }
            if (node.hull() != null) {
                if (hull == null) {
                    hull = new Grid();
                }
                addHull(hull, node, index);
                continue;
            }
            var part = node.part();
            if (part.proceduralTank().isPresent()) {
                var tank = part.proceduralTank().get();
                addProfile(grid, node, index, tank.mesh(), tank.axis(), part.properties().dragCoefficient());
                continue;
            }
            int width = Math.round(part.scale() * 4);
            for (var block : part.blocks()) {
                if (block.state().isAir()) {
                    continue;
                }
                BlockPos a = shipQuarter(node, block.pos());
                BlockPos b = shipQuarter(node, block.pos().offset(1, 1, 1));
                grid.addBlock(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                        width, index, BlockPartProperties.get(block.state()).dragCoefficient());
            }
        }
        if (hull != null) {
            // Hull blocks occupy whole blocks. Expand only the outermost hull faces before
            // resolving occlusion against the quarter-grid parts and procedural shells.
            for (Side side : Side.values()) {
                hull.forEachFace(side, (u, v, face) ->
                        grid.addFace(side, face.depth() * 4, u * 4, v * 4, 4, face.node(), face.coefficient()));
            }
        }
        return grid.summarize(design.nodes().size());
    }

    private static void addProfile(Grid grid, ShipDesign.Node node, int index, List<Quad> mesh, double axisOffset, double drag) {
        ProfileProjection.rasterize(mesh, point -> {
            var transformed = node.point(new Vec3(point.x() + axisOffset, point.y(), point.z() + axisOffset));
            return new Point(transformed.x, transformed.y, transformed.z);
        }, (axis, positive, depth, u, v) ->
                grid.addFace(AeroProjection.Side.of(axis, positive ? 1 : -1), depth, u, v, 1, index, drag));
    }

    static BlockPos shipQuarter(ShipDesign.Node node, BlockPos modelPoint) {
        return PartPose.snap(node.point(Vec3.atLowerCornerOf(modelPoint)));
    }

    private static void addHull(Grid grid, ShipDesign.Node node, int index) {
        var origin = node.hullOrigin();
        node.hull().forEach((pos, material) -> {
            if (!NoseConeBlock.isMarker(material.state())) {
                BlockPos corner = origin.offset(pos);
                grid.addBlock(corner.getX(), corner.getY(), corner.getZ(), 1, index,
                        BlockPartProperties.get(material.state()).dragCoefficient());
            }
        });
    }
}
