package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Side;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.ProfileProjection;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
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
            // Templates use the same drag coefficient as their former iron backing.
            double drag = BlockPartProperties.get(Blocks.IRON_BLOCK.defaultBlockState()).dragCoefficient();
            for (BlockPos block : BlockPos.betweenClosed(BlockPos.ZERO, part.size().offset(-1, -1, -1))) {
                BlockPos a = shipQuarter(node, block);
                BlockPos b = shipQuarter(node, block.offset(1, 1, 1));
                grid.addBlock(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                        4, index, drag);
            }
        }
        return grid.summarize(design.nodes().size(), hull);
    }

    private static void addProfile(Grid grid, ShipDesign.Node node, int index, List<Quad> mesh, double axisOffset, double drag) {
        UnaryOperator<Point> transform = point -> {
            var transformed = node.point(new Vec3(point.x() + axisOffset, point.y(), point.z() + axisOffset));
            return new Point(transformed.x, transformed.y, transformed.z);
        };
        ProfileProjection.FaceConsumer consumer = (axis, positive, depth, u, v) ->
                grid.addFace(Side.of(axis, positive ? 1 : -1), depth, u, v, 1, index, drag);
        ProfileProjection.rasterize(mesh, transform, consumer);
        if (MarkerShellAssembly.isShield(node)) {
            ProfileProjection.shieldFace(node.shell().profile().radius(), transform, consumer);
        }
    }

    static BlockPos shipQuarter(ShipDesign.Node node, BlockPos modelPoint) {
        return PartPose.snap(node.point(Vec3.atLowerCornerOf(modelPoint)));
    }

    private static void addHull(Grid grid, ShipDesign.Node node, int index) {
        var origin = node.hullOrigin();
        node.hull().forEach((pos, material) -> {
            if (!ShellMarkerBlock.isMarker(material.state())) {
                BlockPos corner = origin.offset(pos);
                grid.addBlock(corner.getX(), corner.getY(), corner.getZ(), 1, index,
                        BlockPartProperties.get(material.state()).dragCoefficient());
            }
        });
    }
}
