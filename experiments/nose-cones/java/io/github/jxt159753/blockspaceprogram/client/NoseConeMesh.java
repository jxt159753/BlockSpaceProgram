package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** Lit block-atlas mesh with one texture repeat per metre and fixed-width trim. */
final class NoseConeMesh {
    private static final double PIXEL = 1.0 / 16;
    private static final double RIM = 0.08;
    private static final double EPSILON = 1e-8;
    private static final double RIVET_SPACING = 0.25;
    private static final int DARK = 0xFF474D56;
    private static final int LIGHT = 0xFFD0D4D9;
    private static final int RIVET = 0xFF6F747D;

    private NoseConeMesh() {}

    static void bake(RevolvedShell shell, TextureAtlasSprite sprite, VertexConsumer vertices) {
        var appearance = shell.nose().orElseThrow();
        var profile = shell.geometry();
        var template = appearance.style().silhouette();
        double height = profile.height();
        double diameter = 2 * profile.radius();
        double accent = template.accentStart() * height;
        double accentBottom = template == NoseConeProfile.CONE ? accent - 0.075 * diameter : accent;
        double accentTop = template == NoseConeProfile.CONE ? accent + 0.075 * diameter : height;
        if (template == NoseConeProfile.DOME) {
            accentBottom = heightAtRadius(profile, diameter * 0.075);
        }
        int paint = 0xFF000000 | appearance.color().getTextureDiffuseColor();
        int accentColor = template == NoseConeProfile.BLUNT ? LIGHT : DARK;
        int seam = FastColor.ARGB32.lerp(0.38F, paint, LIGHT);
        int panel = RevolvedProfile.SECTORS / (template == NoseConeProfile.OGIVE ? 4 : 8);
        boolean blunt = template == NoseConeProfile.BLUNT;
        var bands = new ArrayList<>(List.of(RIM, accentBottom, accentTop));
        if (blunt) {
            bands.add(RIM + PIXEL);
            bands.add(RIM + 2 * PIXEL);
        }
        bands.sort(Comparator.naturalOrder());
        var rings = profile.rings();
        var mesh = profile.mesh(0, 2 * Math.PI, false);
        double travelled = 0;
        int count = 0;
        for (int i = 1; i < rings.size(); i++) {
            var low = rings.get(i - 1);
            var high = rings.get(i);
            double rise = high.y() - low.y();
            double slant = Math.hypot(rise, high.radius() - low.radius());
            var pieces = splits(low.y(), rise, travelled, slant, bands);
            for (int slice = 1; slice < pieces.size(); slice++) {
                double from = pieces.get(slice - 1);
                double to = pieces.get(slice);
                double middle = (from + to) / 2;
                double y = Mth.lerp(middle, low.y(), high.y());
                double width = 2 * Math.PI * Mth.lerp(middle, low.radius(), high.radius()) / RevolvedProfile.SECTORS;
                double v = travelled + from * slant;
                double vBase = Math.floor(v + EPSILON);
                boolean trim = y < RIM || y >= accentBottom && y < accentTop;
                int color = y < RIM ? LIGHT : trim ? accentColor : paint;
                boolean rivets = blunt && !trim && y >= RIM + PIXEL && y < RIM + 2 * PIXEL;
                for (int sector = 0; sector < RevolvedProfile.SECTORS; sector++) {
                    var quad = mesh.get((i - 1) * RevolvedProfile.SECTORS + sector);
                    int inPanel = sector % panel;
                    count += strip(vertices, sprite, quad, from, to, v - vBase, travelled + to * slant - vBase,
                            width, inPanel, panel, color, seam, trim, rivets);
                }
            }
            travelled += slant;
        }
        if (NoseConeMetrics.ENABLED) {
            LogUtils.getLogger().info("Nose cone mesh: style={} diameter={} height={} vertices={}",
                    appearance.style().getSerializedName(), diameter, height, count);
        }
    }

    private static List<Double> splits(double y, double rise, double travelled, double slant, List<Double> bands) {
        var splits = new ArrayList<Double>();
        splits.add(0.0);
        for (double band : bands) {
            double t = (band - y) / rise;
            if (t > EPSILON && t < 1 - EPSILON) {
                splits.add(t);
            }
        }
        for (double repeat = Math.floor(travelled) + 1; repeat < travelled + slant - EPSILON; repeat++) {
            double t = (repeat - travelled) / slant;
            if (t > EPSILON) {
                splits.add(t);
            }
        }
        splits.add(1.0);
        splits.sort(Comparator.naturalOrder());
        return splits;
    }

    private static int strip(VertexConsumer vertices, TextureAtlasSprite sprite, Quad quad, double from, double to,
            double v0, double v1, double width, int sector, int panel, int color, int seam, boolean trim, boolean rivets) {
        if (width < EPSILON || to - from < EPSILON) {
            return 0;
        }
        double start = sector * width;
        double end = start + width;
        double seamLeft = !trim && sector == 0 ? Math.min(end, start + PIXEL / 2) : start;
        double seamRight = !trim && sector == panel - 1 ? Math.max(start, end - PIXEL / 2) : end;
        int count = 0;
        for (double u = start; u < end - EPSILON;) {
            double repeat = Math.floor(u + EPSILON);
            double next = Math.min(end, repeat + 1);
            if (seamLeft > u + EPSILON) {
                next = Math.min(next, seamLeft);
            }
            if (seamRight > u + EPSILON) {
                next = Math.min(next, seamRight);
            }
            if (rivets) {
                double rivet = Math.floor((u + EPSILON) / RIVET_SPACING) * RIVET_SPACING;
                next = Math.min(next, u < rivet + PIXEL - EPSILON ? rivet + PIXEL : rivet + RIVET_SPACING);
            }
            double middle = (u + next) / 2;
            int shade = color;
            if (middle < seamLeft || middle > seamRight) {
                shade = seam;
            } else if (rivets && middle % RIVET_SPACING < PIXEL) {
                shade = RIVET;
            }
            float left = sprite.getU((float) (u - repeat));
            float right = sprite.getU((float) (next - repeat));
            float bottom = sprite.getV((float) (1 - v0));
            float top = sprite.getV((float) (1 - v1));
            double a = (u - start) / width;
            double b = (next - start) / width;
            put(vertices, quad, a, from, left, bottom, shade);
            put(vertices, quad, a, to, left, top, shade);
            put(vertices, quad, b, to, right, top, shade);
            put(vertices, quad, b, from, right, bottom, shade);
            count += 4;
            u = next;
        }
        return count;
    }

    private static double heightAtRadius(RevolvedProfile profile, double radius) {
        var rings = profile.rings();
        for (int i = 1; i < rings.size(); i++) {
            var high = rings.get(i);
            if (high.radius() <= radius) {
                var low = rings.get(i - 1);
                return Mth.lerp((low.radius() - radius) / (low.radius() - high.radius()), low.y(), high.y());
            }
        }
        return profile.height();
    }

    private static void put(VertexConsumer buffer, Quad quad, double u, double v, float textureU, float textureV, int color) {
        var point = interpolate(quad.a().position(), quad.b().position(), quad.c().position(), quad.d().position(), u, v);
        var normal = interpolate(quad.a().normal(), quad.b().normal(), quad.c().normal(), quad.d().normal(), u, v);
        double length = Math.sqrt(normal.x() * normal.x() + normal.y() * normal.y() + normal.z() * normal.z());
        buffer.addVertex((float) point.x(), (float) point.y(), (float) point.z()).setColor(color)
                .setUv(textureU, textureV).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0)
                .setNormal((float) (normal.x() / length), (float) (normal.y() / length), (float) (normal.z() / length));
    }

    private static Point interpolate(Point a, Point b, Point c, Point d, double u, double v) {
        return new Point(Mth.lerp(u, Mth.lerp(v, a.x(), b.x()), Mth.lerp(v, d.x(), c.x())),
                Mth.lerp(u, Mth.lerp(v, a.y(), b.y()), Mth.lerp(v, d.y(), c.y())),
                Mth.lerp(u, Mth.lerp(v, a.z(), b.z()), Mth.lerp(v, d.z(), c.z())));
    }
}
