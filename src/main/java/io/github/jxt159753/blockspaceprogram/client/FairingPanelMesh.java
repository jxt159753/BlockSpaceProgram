package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.client.FairingPanelModel.Layout;
import io.github.jxt159753.blockspaceprogram.client.FairingPanelModel.CornerJoin;
import io.github.jxt159753.blockspaceprogram.client.FairingPanelModel.Profile;
import io.github.jxt159753.blockspaceprogram.part.FairingSlope;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;

/** Clips the unit cube to the panel's slope planes and the 32-sided tank profile. */
final class FairingPanelMesh {
    private static final double EPSILON = 1e-7;
    private static final double ANGLE = Math.PI / 16;
    private static final double APOTHEM = Math.cos(ANGLE / 2);
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 CENTER = new Vec3(0.5, 0.5, 0.5);
    private static final List<Face> CUBE = cube();

    private FairingPanelMesh() {}

    static Map<Direction, List<BakedQuad>> bake(Layout layout, TextureAtlasSprite sprite) {
        var mesh = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
        var faces = CUBE;
        for (var plane : cuts(layout.center())) {
            faces = cut(faces, plane);
        }
        for (var face : faces) {
            var side = face.plane().boundary();
            if (side == null) {
                emit(face, face.points(), sprite, mesh);
            } else if ((layout.covered() & (1 << side.ordinal())) == 0) {
                var neighbor = layout.neighbors().get(side);
                if (neighbor == null) {
                    emit(face, face.points(), sprite, mesh);
                } else {
                    // The shared area is internal. Keep any part of the face exposed by a different profile.
                    var remaining = face.points();
                    for (var neighborPlane : cuts(neighbor)) {
                        var translated = neighborPlane.translated(Vec3.atLowerCornerOf(side.getNormal()));
                        if (remaining.stream().anyMatch(point -> translated.distance(point) > EPSILON)) {
                            emit(face, clip(remaining, translated.reversed()), sprite, mesh);
                            remaining = clip(remaining, translated);
                        }
                        if (remaining.size() < 3) {
                            break;
                        }
                    }
                }
            }
        }
        mesh.replaceAll((side, quads) -> List.copyOf(quads));
        return Map.copyOf(mesh);
    }

    private static List<Plane> cuts(Profile profile) {
        var planes = new ArrayList<Plane>();
        var upper = new Taper[4];
        var lower = new Taper[4];
        for (int edge = 0; edge < 4; edge++) {
            var side = FairingPanelModel.HORIZONTAL[edge];
            var normal = Vec3.atLowerCornerOf(side.getNormal());
            double limit = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            upper[edge] = taper(profile, edge, true);
            lower[edge] = taper(profile, edge, false);
            addTaper(planes, normal, limit, upper[edge], true, null);
            addTaper(planes, normal, limit, lower[edge], false, null);
        }
        int mask = profile.connected();
        if (profile.rounded() && Integer.bitCount(mask) <= 2 && mask != 5 && mask != 10) {
            addLocalRound(planes, profile, upper, lower);
        }
        for (var join : profile.joins()) {
            addCornerJoin(planes, join);
        }
        return planes;
    }

    private static void addLocalRound(List<Plane> planes, Profile profile, Taper[] upper, Taper[] lower) {
        // Centers and radii match the cross sections from models/fuel_tank/generate_assets.py.
        int mask = profile.connected();
        double x = (mask & 2) != 0 ? 1 : (mask & 8) != 0 ? 0 : 0.5;
        double z = (mask & 4) != 0 ? 1 : (mask & 1) != 0 ? 0 : 0.5;
        double radius = Integer.bitCount(mask) == 2 ? 1 : 0.5;
        for (int i = 0; i < 32; i++) {
            double angle = ANGLE * (i + 0.5);
            double nx = Math.cos(angle), nz = Math.sin(angle);
            if (x == 1 && nx > 0 || x == 0 && nx < 0 || z == 1 && nz > 0 || z == 0 && nz < 0) {
                continue;
            }
            var normal = new Vec3(nx, 0, nz);
            var arc = new Arc(x, z, i, Vec3.ZERO, 0);
            double limit = nx * x + nz * z + radius * APOTHEM;
            planes.add(new Plane(normal, limit, null, arc));
            if (!hasJoin(profile, nx, nz, true)) {
                addTaper(planes, normal, limit, roundTaper(upper, nx, nz), true, arc);
            }
            if (!hasJoin(profile, nx, nz, false)) {
                addTaper(planes, normal, limit, roundTaper(lower, nx, nz), false, arc);
            }
        }
    }

    private static boolean hasJoin(Profile profile, double nx, double nz, boolean upper) {
        return profile.joins().stream().anyMatch(join -> join.x() == 0 && join.z() == 0
                && join.upper() == upper && join.matches(nx, nz));
    }

    private static void addCornerJoin(List<Plane> planes, CornerJoin join) {
        double offset = join.slope().inset(join.upper() ? 0 : 1);
        double rate = join.slope().inset(1) - join.slope().inset(0);
        if (!join.upper()) {
            rate = -rate;
        }
        double loss = join.radiusLossPerBlock();
        var inward = new Vec3(-join.sx(), 0, -join.sz());
        var center = new Vec3(join.x() + (join.sx() < 0 ? 1 : 0), 0, join.z() + (join.sz() < 0 ? 1 : 0))
                .add(inward.scale(offset * (1 - loss)));
        var movement = inward.scale(rate * (1 - loss));
        double radius = 1 - offset * loss, radiusRate = -rate * loss;
        for (int i = 0; i < 32; i++) {
            double angle = ANGLE * (i + 0.5);
            double nx = Math.cos(angle), nz = Math.sin(angle);
            if (!join.matches(nx, nz)) {
                continue;
            }
            var horizontal = new Vec3(nx, 0, nz);
            var arc = new Arc(center.x, center.z, i, movement, radiusRate);
            double ny = -horizontal.dot(movement) - radiusRate * APOTHEM;
            planes.add(new Plane(horizontal.add(0, ny, 0), horizontal.dot(center) + radius * APOTHEM, null, arc));
        }
    }

    private static Taper taper(Profile profile, int edge, boolean upper) {
        var slope = profile.slope(edge, upper);
        // Opposing faces on a one-cell-wide tip meet at its center at full height.
        if (slope == FairingSlope.DIAGONAL && profile.slope((edge + 2) % 4, upper) == FairingSlope.DIAGONAL) {
            return new Taper(0.5, 0);
        }
        return new Taper(slope.inset(1) - slope.inset(0), slope.inset(0));
    }

    private static Taper roundTaper(Taper[] tapers, double nx, double nz) {
        var x = tapers[nx > 0 ? 1 : 3];
        var z = tapers[nz > 0 ? 2 : 0];
        double weight = Math.abs(nx) / (Math.abs(nx) + Math.abs(nz));
        return new Taper(APOTHEM * (weight * x.rate() + (1 - weight) * z.rate()),
                APOTHEM * (weight * x.offset() + (1 - weight) * z.offset()));
    }

    private static void addTaper(List<Plane> planes, Vec3 normal, double limit, Taper taper, boolean upper,
            @Nullable Arc arc) {
        if (taper.rate() != 0) {
            double rate = taper.rate();
            planes.add(new Plane(normal.add(0, upper ? rate : -rate, 0),
                    limit - taper.offset() - (upper ? 0 : rate), null, arc));
        }
    }

    private static List<Face> cube() {
        var sides = new ArrayList<Face>();
        for (var side : FairingPanelModel.SIDES) {
            var normal = Vec3.atLowerCornerOf(side.getNormal());
            var center = CENTER.add(normal.scale(0.5));
            var u = (side.getAxis() == Direction.Axis.Y ? EAST : UP).scale(0.5);
            var v = normal.cross(u);
            sides.add(new Face(new Plane(normal, normal.dot(center), side, null),
                    List.of(center.subtract(u).subtract(v), center.add(u).subtract(v),
                            center.add(u).add(v), center.subtract(u).add(v))));
        }
        return List.copyOf(sides);
    }

    private static List<Face> cut(List<Face> faces, Plane plane) {
        var clipped = new ArrayList<Face>();
        var section = new ArrayList<Vec3>();
        boolean crosses = false;
        for (var face : faces) {
            if (face.points().stream().noneMatch(point -> plane.distance(point) > EPSILON)) {
                clipped.add(face);
                continue;
            }
            crosses = true;
            var points = clip(face.points(), plane);
            for (var point : points) {
                if (Math.abs(plane.distance(point)) <= EPSILON
                        && section.stream().noneMatch(existing -> samePoint(existing, point))) {
                    section.add(point);
                }
            }
            if (points.size() >= 3) {
                clipped.add(new Face(face.plane(), points));
            }
        }
        if (!crosses) {
            return faces;
        }
        if (section.size() >= 3) {
            var center = section.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / section.size());
            var n = plane.normal();
            var u = n.cross(Math.abs(n.y) > Math.abs(n.x) + Math.abs(n.z) ? EAST : UP).normalize();
            var v = n.normalize().cross(u);
            section.sort(Comparator.comparingDouble(point -> {
                var delta = point.subtract(center);
                return Math.atan2(delta.dot(v), delta.dot(u));
            }));
            clipped.add(new Face(plane, section));
        }
        return clipped;
    }

    private static List<Vec3> clip(List<Vec3> points, Plane plane) {
        var result = new ArrayList<Vec3>();
        var previous = points.getLast();
        double before = plane.distance(previous);
        for (var point : points) {
            double after = plane.distance(point);
            if ((before < -EPSILON && after > EPSILON) || (before > EPSILON && after < -EPSILON)) {
                result.add(previous.lerp(point, before / (before - after)));
            }
            if (after <= EPSILON) {
                result.add(point);
            }
            previous = point;
            before = after;
        }
        return result;
    }

    private static boolean samePoint(Vec3 a, Vec3 b) {
        return a.distanceToSqr(b) <= EPSILON * EPSILON;
    }

    private static void emit(Face face, List<Vec3> points, TextureAtlasSprite sprite,
            Map<Direction, List<BakedQuad>> mesh) {
        if (points.size() < 3) {
            return;
        }
        var plane = face.plane();
        var side = Direction.getNearest(plane.normal());
        for (int i = 1; i + 1 < points.size(); i += 2) {
            var first = points.getFirst();
            var second = points.get(i);
            var third = points.get(i + 1);
            var last = points.get(Math.min(i + 2, points.size() - 1));
            if (third.subtract(first).cross(last.subtract(second)).lengthSqr() <= EPSILON * EPSILON) {
                continue;
            }
            var quad = new QuadBakingVertexConsumer();
            quad.setSprite(sprite);
            quad.setTintIndex(0);
            quad.setDirection(side);
            quad.setShade(true);
            quad.setHasAmbientOcclusion(false);
            vertex(quad, first, plane, sprite);
            vertex(quad, second, plane, sprite);
            vertex(quad, third, plane, sprite);
            vertex(quad, last, plane, sprite);
            mesh.computeIfAbsent(side, ignored -> new ArrayList<>()).add(quad.bakeQuad());
        }
    }

    private static void vertex(QuadBakingVertexConsumer quad, Vec3 point, Plane plane, TextureAtlasSprite sprite) {
        var normal = plane.normal();
        boolean horizontal = Math.abs(normal.x) + Math.abs(normal.z) == 0;
        double u = horizontal || Math.abs(normal.z) > Math.abs(normal.x) ? point.x : point.z;
        double v = horizontal ? point.z : 1 - point.y;
        if (plane.arc() != null) {
            var arc = plane.arc();
            var radial = new Vec3(point.x - arc.x(), 0, point.z - arc.z()).subtract(arc.movement().scale(point.y)).normalize();
            if (radial.lengthSqr() == 0) {
                radial = new Vec3(normal.x, 0, normal.z);
            }
            double angle = Math.atan2(normal.x * radial.z - normal.z * radial.x, normal.x * radial.x + normal.z * radial.z);
            // Unroll the arc in equal lengths, with an integer number of tiles along each exposed corner.
            u = (arc.step() % 8 + 0.5 + angle / ANGLE) / 8;
            double ny = arc.movement().lengthSqr() != 0 ? -radial.dot(arc.movement()) - arc.radiusRate() : normal.y / APOTHEM;
            normal = new Vec3(radial.x, ny, radial.z);
        }
        normal = normal.normalize();
        quad.addVertex(unit(point.x), unit(point.y), unit(point.z)).setColor(255, 255, 255, 255)
                .setUv(sprite.getU(unit(u)), sprite.getV(unit(v))).setNormal((float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static float unit(double value) {
        return (float) Math.clamp(value, 0, 1);
    }

    private record Face(Plane plane, List<Vec3> points) {}

    private record Taper(double rate, double offset) {}

    private record Arc(double x, double z, int step, Vec3 movement, double radiusRate) {}

    private record Plane(Vec3 normal, double limit, @Nullable Direction boundary, @Nullable Arc arc) {
        double distance(Vec3 point) {
            return normal.dot(point) - limit;
        }

        Plane translated(Vec3 offset) {
            return new Plane(normal, limit + normal.dot(offset), boundary, arc);
        }

        Plane reversed() {
            return new Plane(normal.scale(-1), -limit, boundary, arc);
        }
    }
}
