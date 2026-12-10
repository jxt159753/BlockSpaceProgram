package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class AssemblySeparations {
    private AssemblySeparations() {}

    static List<Outline> outlines(ShipDesign design, List<HullFairings.Group> fairings) {
        var fairingLinks = new BitSet();
        fairings.forEach(fairing -> fairing.links().forEach(fairingLinks::set));
        var outlines = new ArrayList<Outline>();
        for (int index = 0; index < design.links().size(); index++) {
            var link = design.links().get(index);
            if (!link.separable() || link.separationStage() < 0 || fairingLinks.get(index)) {
                continue;
            }
            List<Edge> edges;
            if (link.cutFaces().isEmpty()) {
                edges = connector(design, link.first());
                if (edges.isEmpty()) {
                    edges = connector(design, link.second());
                }
                if (edges.isEmpty()) {
                    var side = design.nodes().get(link.first().node()).hull() != null ? link.first() : link.second();
                    var hull = design.nodes().get(side.node());
                    if (hull.hull() != null) {
                        var block = BlockPos.containing(hull.point(side.anchor()).relative(side.normal(), -0.5));
                        edges = perimeter(List.of(new ShipDesign.CutFace(block, side.normal())), BlockPos.ZERO);
                    }
                }
            } else {
                var origin = BlockPos.containing(design.nodes().get(link.first().node()).pose().position());
                edges = perimeter(link.cutFaces(), origin);
            }
            if (!edges.isEmpty()) {
                outlines.add(new Outline(index, edges));
            }
        }
        return outlines;
    }

    static List<Edge> perimeter(List<ShipDesign.CutFace> faces, BlockPos origin) {
        var boundary = new LinkedHashSet<GridEdge>();
        for (var face : faces) {
            var normal = face.normal();
            var cell = origin.offset(face.block());
            var corner = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? cell.relative(normal) : cell;
            for (var side : Direction.values()) {
                if (side.getAxis() == normal.getAxis()) {
                    continue;
                }
                var start = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? corner.relative(side) : corner;
                var along = normal.getAxis() != Direction.Axis.X && side.getAxis() != Direction.Axis.X ? Direction.EAST
                        : normal.getAxis() != Direction.Axis.Y && side.getAxis() != Direction.Axis.Y ? Direction.UP : Direction.SOUTH;
                var edge = new GridEdge(start, along);
                // An edge shared by two cut faces is inside the cut, regardless of face orientation.
                if (!boundary.add(edge)) {
                    boundary.remove(edge);
                }
            }
        }
        var edges = new ArrayList<Edge>();
        for (var edge : boundary) {
            var start = edge.start();
            var along = edge.along();
            if (boundary.contains(new GridEdge(start.relative(along.getOpposite()), along))) {
                continue;
            }
            var end = start.relative(along);
            while (boundary.contains(new GridEdge(end, along))) {
                end = end.relative(along);
            }
            edges.add(new Edge(Vec3.atLowerCornerOf(start), Vec3.atLowerCornerOf(end)));
        }
        return edges;
    }

    private static List<Edge> connector(ShipDesign design, ShipDesign.Endpoint end) {
        var node = design.nodes().get(end.node());
        if (node.part() == null || end.marker() < 0) {
            return List.of();
        }
        var marker = node.part().connectors().get(end.marker());
        return marker.kind().separable()
                ? rectangle(node.transform(marker.modelFace()), node.pose().rotation().rotate(marker.normal()))
                : List.of();
    }

    static List<Edge> rectangle(AABB face, Direction normal) {
        Vec3 lower = new Vec3(face.minX, face.minY, face.minZ);
        Vec3 upper = new Vec3(face.maxX, face.maxY, face.maxZ);
        Vec3 side = switch (normal.getAxis()) {
            case X -> new Vec3(0, face.getYsize(), 0);
            case Y, Z -> new Vec3(face.getXsize(), 0, 0);
        };
        Vec3 left = lower.add(side);
        Vec3 right = upper.subtract(side);
        return List.of(new Edge(lower, left), new Edge(left, upper), new Edge(upper, right), new Edge(right, lower));
    }

    static BitSet detachedNodes(ShipDesign design, int cut) {
        var detached = new BitSet();
        design.tree(Set.of()).forEach(branch -> detached.set(branch.node()));
        design.tree(Set.of(cut)).forEach(branch -> detached.clear(branch.node()));
        return detached;
    }

    record Outline(int link, List<Edge> edges) {}

    record Edge(Vec3 start, Vec3 end) {}

    private record GridEdge(BlockPos start, Direction along) {}
}
