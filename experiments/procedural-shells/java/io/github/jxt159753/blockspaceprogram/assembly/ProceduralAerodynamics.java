package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import io.github.jxt159753.blockspaceprogram.part.ProfileProjection;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;

final class ProceduralAerodynamics {
    private ProceduralAerodynamics() {}

    static void add(AeroProjection.Grid grid, ShipDesign.Node node, int index, ProceduralPart shape) {
        double coefficient = node.part().properties().dragCoefficient();
        ProfileProjection.rasterize(shape.profile().mesh(shape.start(), shape.span(), !shape.isCover()), point -> {
            var transformed = node.point(shape.point(point));
            return new Point(transformed.x, transformed.y, transformed.z);
        }, (axis, positive, depth, u, v) ->
                grid.addFace(AeroProjection.Side.of(axis, positive ? 1 : -1), depth, u, v, 1, index, coefficient));
    }
}