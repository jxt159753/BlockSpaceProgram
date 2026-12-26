package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleToIntFunction;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;

/** The block tank paint and bands on a lit, 48-segment shell. */
final class SmoothTankMesh {
    private static final double RIM = 0.10;
    private static final double HALF_SEAM = 1.0 / 32;
    // The built-in paint, seam, rim and cap sprites are 64 pixels wide.
    private static final double TILE_METRES = 4;

    private SmoothTankMesh() {}

    static void bake(Shell shell, VertexConsumer vertices) {
        var profile = shell.profile();
        var mesh = profile.mesh(0, 2 * Math.PI, true);
        var bands = bands(0, profile.height(), shell.bottomEnd(), shell.topEnd(), shell.seams(),
                y -> shell.layers().get(Mth.floor(y)).color());
        boolean bottomCut = shell.bottomEnd() && shell.layers().getFirst().bottomClamp();
        boolean topCut = shell.topEnd() && shell.layers().getLast().topClamp();
        if (bottomCut) {
            bands.set(0, bands.getFirst().asClamp());
        }
        if (topCut) {
            bands.set(bands.size() - 1, bands.getLast().asClamp());
        }
        bakeWall(vertices, profile, mesh, bands, false);

        var lower = ShellMesh.sprite(bottomCut ? "fuel_tank_marked_cap" : "fuel_tank_cap");
        var upper = ShellMesh.sprite(topCut ? "fuel_tank_marked_cap" : "fuel_tank_cap");
        int firstCap = (profile.rings().size() - 1) * RevolvedProfile.SECTORS;
        for (int i = firstCap; i < mesh.size(); i += 2) {
            if (shell.bottomEnd()) {
                var quad = mesh.get(i);
                tile(vertices, lower, -1, List.of(cap(quad.a()), cap(quad.b()), cap(quad.c())), false);
            }
            if (shell.topEnd()) {
                var quad = mesh.get(i + 1);
                tile(vertices, upper, -1, List.of(cap(quad.a()), cap(quad.b()), cap(quad.c())), false);
            }
        }
    }

    static void bakeInterstage(RevolvedShell shell, VertexConsumer vertices) {
        var profile = shell.profile();
        double bottom = profile.rings().getFirst().y();
        double top = profile.rings().getLast().y();
        var seams = new ArrayList<Double>();
        for (int metre = 1; metre < profile.height(); metre++) {
            seams.add(bottom + metre);
        }
        var bands = bands(bottom, top, true, true, seams, y -> shell.interstageColor().getTextureDiffuseColor());
        bakeWall(vertices, profile, shell.mesh(), bands, true);
        bakeRimBacking(vertices, profile, bottom, 1, bands.getFirst().sprite());
        bakeRimBacking(vertices, profile, top, -1, bands.getLast().sprite());
    }

    private static void bakeRimBacking(VertexConsumer vertices, RevolvedProfile profile, double y, int inward,
            TextureAtlasSprite rim) {
        // Cover rasterization cracks where independently drawn tank and interstage rims meet.
        // The backing crosses the join inside the wall so no exterior faces overlap.
        double overlap = Math.min(1.0 / 64, profile.height() / 4);
        double radius = Math.min(profile.radiusAt(y), profile.radiusAt(y + inward * overlap)) - 1.0 / 128;
        if (radius <= 0) {
            return;
        }
        var backing = new RevolvedProfile(List.of(new Ring(y - overlap, radius), new Ring(y + overlap, radius)));
        bakeWall(vertices, backing, backing.mesh(0, Math.TAU, false),
                List.of(new Band(y - overlap, y + overlap, rim, -1)), true);
    }

    private static void bakeWall(VertexConsumer vertices, RevolvedProfile profile, List<Quad> mesh,
            List<Band> bands, boolean open) {
        var rings = profile.rings();
        for (int index = 0; index + 1 < rings.size(); index++) {
            var lower = rings.get(index);
            var upper = rings.get(index + 1);
            double height = upper.y() - lower.y();
            double rise = Math.abs(upper.radius() - lower.radius());
            double coneScale = rise / Math.hypot(height, rise);
            for (var band : bands) {
                double from = Math.max(lower.y(), band.from());
                double to = Math.min(upper.y(), band.to());
                if (from >= to) {
                    continue;
                }
                for (int sector = 0; sector < RevolvedProfile.SECTORS; sector++) {
                    var quad = mesh.get(index * RevolvedProfile.SECTORS + sector);
                    double a = Math.TAU * sector / RevolvedProfile.SECTORS;
                    double b = Math.TAU * (sector + 1) / RevolvedProfile.SECTORS;
                    tile(vertices, band.sprite(), band.tint(), List.of(
                            wall(ShellMesh.atHeight(quad.a(), quad.b(), from), a, coneScale),
                            wall(ShellMesh.atHeight(quad.a(), quad.b(), to), a, coneScale),
                            wall(ShellMesh.atHeight(quad.d(), quad.c(), to), b, coneScale),
                            wall(ShellMesh.atHeight(quad.d(), quad.c(), from), b, coneScale)), open);
                }
            }
        }
    }

    private static List<Band> bands(double bottom, double top, boolean bottomEnd, boolean topEnd, List<Double> seams,
            DoubleToIntFunction colorAt) {
        var paint = ShellMesh.sprite("fuel_tank_paint");
        var seam = ShellMesh.sprite("fuel_tank_band");
        var rim = ShellMesh.sprite("fuel_tank_rim");
        double trim = Math.min(RIM, (top - bottom) / 2);
        double from = bottomEnd ? bottom + trim : bottom;
        double end = topEnd ? top - trim : top;
        var bands = new ArrayList<Band>();
        if (bottomEnd) {
            bands.add(new Band(bottom, from, rim, -1));
        }
        for (double y : seams) {
            double low = Math.max(from, y - HALF_SEAM);
            double high = Math.min(end, y + HALF_SEAM);
            if (low < high) {
                addPaint(bands, paint, colorAt, from, low);
                bands.add(new Band(low, high, seam, -1));
                from = high;
            }
        }
        addPaint(bands, paint, colorAt, from, end);
        if (topEnd) {
            bands.add(new Band(end, top, rim, -1));
        }
        return bands;
    }

    private static void addPaint(List<Band> bands, TextureAtlasSprite paint, DoubleToIntFunction colorAt, double from,
            double to) {
        if (from < to) {
            // Use the same paint texture and dye tint as the rounded blocks.
            bands.add(new Band(from, to, paint, 0xFF000000 | colorAt.applyAsInt((from + to) / 2)));
        }
    }

    private static TexturedVertex wall(Vertex vertex, double angle, double coneScale) {
        var point = vertex.position();
        double radius = Math.hypot(point.x(), point.z());
        if (coneScale == 0) {
            return new TexturedVertex(vertex, radius * angle, -point.y());
        }
        // Unroll a conical frustum onto a flat sector to keep the texture scale on the slope.
        double slant = radius / coneScale;
        double bearing = angle * coneScale;
        return new TexturedVertex(vertex, slant * Math.sin(bearing), slant * Math.cos(bearing));
    }

    private static TexturedVertex cap(Vertex vertex) {
        var point = vertex.position();
        return new TexturedVertex(vertex, point.x() + TILE_METRES / 2, point.z() + TILE_METRES / 2);
    }

    private static void tile(VertexConsumer vertices, TextureAtlasSprite sprite, int tint, List<TexturedVertex> polygon,
            boolean open) {
        double minU = Double.POSITIVE_INFINITY, minV = Double.POSITIVE_INFINITY;
        double maxU = Double.NEGATIVE_INFINITY, maxV = Double.NEGATIVE_INFINITY;
        for (var vertex : polygon) {
            minU = Math.min(minU, vertex.u());
            maxU = Math.max(maxU, vertex.u());
            minV = Math.min(minV, vertex.v());
            maxV = Math.max(maxV, vertex.v());
        }
        for (double u = tileStart(minU); u < maxU; u += TILE_METRES) {
            var column = clip(clip(polygon, TexturedVertex::u, u, true), TexturedVertex::u, u + TILE_METRES, false);
            for (double v = tileStart(minV); v < maxV && column.size() >= 3; v += TILE_METRES) {
                var piece = clip(clip(column, TexturedVertex::v, v, true), TexturedVertex::v, v + TILE_METRES, false);
                for (int index = 1; index + 1 < piece.size(); index += 2) {
                    var a = piece.getFirst();
                    var b = piece.get(index);
                    var c = piece.get(index + 1);
                    var d = piece.get(Math.min(index + 2, piece.size() - 1));
                    put(vertices, sprite, tint, a, u, v, 1);
                    put(vertices, sprite, tint, b, u, v, 1);
                    put(vertices, sprite, tint, c, u, v, 1);
                    put(vertices, sprite, tint, d, u, v, 1);
                    if (open) {
                        put(vertices, sprite, tint, d, u, v, -1);
                        put(vertices, sprite, tint, c, u, v, -1);
                        put(vertices, sprite, tint, b, u, v, -1);
                        put(vertices, sprite, tint, a, u, v, -1);
                    }
                }
            }
        }
    }

    private static double tileStart(double metres) {
        return Math.floor(metres / TILE_METRES) * TILE_METRES;
    }

    private static List<TexturedVertex> clip(List<TexturedVertex> polygon, ToDoubleFunction<TexturedVertex> axis,
            double limit, boolean lower) {
        if (polygon.isEmpty()) {
            return polygon;
        }
        var result = new ArrayList<TexturedVertex>(polygon.size() + 1);
        var previous = polygon.getLast();
        double before = axis.applyAsDouble(previous) - limit;
        for (var current : polygon) {
            double after = axis.applyAsDouble(current) - limit;
            if (before < 0 && after > 0 || before > 0 && after < 0) {
                double t = before / (before - after);
                result.add(new TexturedVertex(ShellMesh.interpolate(previous.vertex(), current.vertex(), t),
                        Mth.lerp(t, previous.u(), current.u()), Mth.lerp(t, previous.v(), current.v())));
            }
            if (lower ? after >= 0 : after <= 0) {
                result.add(current);
            }
            previous = current;
            before = after;
        }
        return result;
    }

    private static void put(VertexConsumer vertices, TextureAtlasSprite sprite, int tint,
            TexturedVertex vertex, double u, double v, int side) {
        float textureU = (float) Mth.clamp((vertex.u() - u) / TILE_METRES, 0, 1);
        float textureV = (float) Mth.clamp((vertex.v() - v) / TILE_METRES, 0, 1);
        ShellMesh.putLit(vertices, vertex.vertex(), sprite.getU(textureU), sprite.getV(textureV), tint, side);
    }

    private record Band(double from, double to, TextureAtlasSprite sprite, int tint) {
        Band asClamp() {
            return new Band(from, to, ShellMesh.sprite("fuel_tank_smooth_clamp"), -1);
        }
    }

    private record TexturedVertex(Vertex vertex, double u, double v) {}
}
