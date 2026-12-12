package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Renderable geometry cached for one assembly diagnostic. */
final class AssemblyDiagnosticMarkers {
    static final double OUTSET = 0.008;
    private static final Direction[] SIDES = Direction.values();
    private final List<AABB> cells;
    private final List<Face> faces;
    private final List<Quad> ghost;
    @Nullable private final AABB frame;
    @Nullable private final AssemblyDiagnostic.Arrow arrow;
    @Nullable private final AABB bounds;
    private final int color;

    AssemblyDiagnosticMarkers(AssemblyDiagnostic diagnostic) {
        color = diagnostic.isError() ? AssemblyColors.ERROR : AssemblyColors.WARNING;
        cells = diagnostic.cells().stream().map(cell -> new AABB(cell).inflate(OUTSET)).toList();
        faces = diagnostic.faces().stream().map(face -> new Face(AssemblyViewport.surfaceFace(new AABB(face.block()),
                face.normal()).move(Vec3.ZERO.relative(face.normal(), OUTSET * 2)), face.normal())).toList();
        frame = diagnostic.frame() == null ? null : new AABB(Vec3.atLowerCornerOf(diagnostic.frame().min()),
                Vec3.atLowerCornerOf(diagnostic.frame().max())).move(0, OUTSET, 0);
        arrow = diagnostic.arrow();
        var volumes = new ArrayList<>(cells);
        faces.forEach(face -> volumes.add(face.box()));
        if (frame != null) {
            volumes.add(frame);
        }
        if (arrow != null) {
            volumes.add(new AABB(arrow.start(), tip()).inflate(0.25));
        }
        var envelope = diagnostic.ghost();
        if (envelope == null) {
            ghost = List.of();
        } else {
            var profile = envelope.profile().tessellateFairing(envelope.style().silhouette());
            ghost = profile.mesh(0, Math.PI * 2, false).stream().map(quad -> new Quad(
                    point(quad.a().position()).add(envelope.axis()), point(quad.b().position()).add(envelope.axis()),
                    point(quad.c().position()).add(envelope.axis()), point(quad.d().position()).add(envelope.axis()),
                    point(quad.a().normal()).add(point(quad.c().normal())))).toList();
            double radius = profile.radius();
            volumes.add(new AABB(-radius, profile.rings().getFirst().y(), -radius,
                    radius, profile.rings().getLast().y(), radius).move(envelope.axis()));
        }
        bounds = volumes.stream().reduce(AABB::minmax).orElse(null);
    }

    @Nullable AABB bounds() {
        return bounds;
    }

    void renderGhost(PoseStack pose, VertexConsumer vertices, Vec3 towardViewer, boolean selected) {
        int tint = tint(64, AssemblyColors.NEUTRAL, selected);
        for (var quad : ghost) {
            if (quad.normal().dot(towardViewer) > 0) {
                drawQuad(pose, vertices, quad.a(), quad.b(), quad.c(), quad.d(), tint);
            }
        }
    }

    void fill(PoseStack pose, VertexConsumer vertices, Vec3 towardViewer, boolean selected) {
        int tint = tint(115, color, selected);
        for (var cell : cells) {
            fillCell(pose, vertices, towardViewer, cell, tint);
        }
        for (var face : faces) {
            fillFace(pose, vertices, face.box(), face.normal(), tint);
        }
    }

    void outline(PoseStack pose, VertexConsumer lines, boolean selected) {
        int tint = tint(255, color, selected);
        cells.forEach(box -> AssemblyViewport.renderBox(pose, lines, box, tint));
        faces.forEach(face -> AssemblyViewport.renderFace(pose, lines, face.box(), face.normal(), tint));
        if (frame != null) {
            AssemblyViewport.renderFace(pose, lines, frame, Direction.UP, tint);
        }
        if (arrow != null) {
            int arrowColor = liftLabel() == null ? tint : tint(255, AssemblyColors.NEUTRAL, selected);
            var perpendicular = arrow.direction().getAxis() == Direction.Axis.X ? Direction.UP : Direction.EAST;
            var tip = tip();
            var head = tip.relative(arrow.direction().getOpposite(), 0.36);
            AssemblyViewport.renderLine(pose, lines, arrow.start(), tip, arrowColor);
            AssemblyViewport.renderLine(pose, lines, tip, head.relative(perpendicular, 0.19), arrowColor);
            AssemblyViewport.renderLine(pose, lines, tip, head.relative(perpendicular.getOpposite(), 0.19), arrowColor);
        }
    }

    @Nullable String liftLabel() {
        return ghost.isEmpty() || arrow == null ? null : "+" + arrow.blocks();
    }

    Vec3 tip() {
        return arrow.start().relative(arrow.direction(), arrow.blocks());
    }

    static void fillCell(PoseStack pose, VertexConsumer vertices, Vec3 towardViewer, AABB cell, int tint) {
        for (var side : SIDES) {
            int sign = side.getAxisDirection().getStep();
            if (side.getAxis().choose(towardViewer.x, towardViewer.y, towardViewer.z) * sign > 0) {
                fillFace(pose, vertices, cell, side, tint);
            }
        }
    }

    private static void fillFace(PoseStack pose, VertexConsumer vertices, AABB box, Direction normal, int tint) {
        var axis = normal.getAxis();
        double depth = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
        var matrix = pose.last();
        switch (axis) {
            case X -> {
                vertices.addVertex(matrix, (float) depth, (float) box.minY, (float) box.minZ).setColor(tint);
                vertices.addVertex(matrix, (float) depth, (float) box.maxY, (float) box.minZ).setColor(tint);
                vertices.addVertex(matrix, (float) depth, (float) box.maxY, (float) box.maxZ).setColor(tint);
                vertices.addVertex(matrix, (float) depth, (float) box.minY, (float) box.maxZ).setColor(tint);
            }
            case Y -> {
                vertices.addVertex(matrix, (float) box.minX, (float) depth, (float) box.minZ).setColor(tint);
                vertices.addVertex(matrix, (float) box.maxX, (float) depth, (float) box.minZ).setColor(tint);
                vertices.addVertex(matrix, (float) box.maxX, (float) depth, (float) box.maxZ).setColor(tint);
                vertices.addVertex(matrix, (float) box.minX, (float) depth, (float) box.maxZ).setColor(tint);
            }
            case Z -> {
                vertices.addVertex(matrix, (float) box.minX, (float) box.minY, (float) depth).setColor(tint);
                vertices.addVertex(matrix, (float) box.maxX, (float) box.minY, (float) depth).setColor(tint);
                vertices.addVertex(matrix, (float) box.maxX, (float) box.maxY, (float) depth).setColor(tint);
                vertices.addVertex(matrix, (float) box.minX, (float) box.maxY, (float) depth).setColor(tint);
            }
        }
    }

    private static void drawQuad(PoseStack pose, VertexConsumer vertices, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int tint) {
        vertex(pose, vertices, a, tint);
        vertex(pose, vertices, b, tint);
        vertex(pose, vertices, c, tint);
        vertex(pose, vertices, d, tint);
    }

    private static void vertex(PoseStack pose, VertexConsumer vertices, Vec3 point, int tint) {
        vertices.addVertex(pose.last(), (float) point.x, (float) point.y, (float) point.z).setColor(tint);
    }

    static int tint(int alpha, int color, boolean selected) {
        return FastColor.ARGB32.color(selected ? alpha : alpha * 2 / 5, color);
    }

    private static Vec3 point(RevolvedProfile.Point point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    private record Face(AABB box, Direction normal) {}
    private record Quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal) {}
}
