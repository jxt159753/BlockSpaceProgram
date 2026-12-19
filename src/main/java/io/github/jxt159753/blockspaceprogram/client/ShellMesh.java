package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** Bakes the shell into the same lit block-atlas mesh used by installed parts. */
final class ShellMesh {
    private static final int SECTORS_PER_PANEL = RevolvedProfile.SECTORS / 16;
    private static final float TRIM_V = 2F / 32;
    private static final double TANK_RIM = 0.10;
    private static final double TANK_HALF_SEAM = 1.0 / 32;

    private ShellMesh() {}

    static void bake(RevolvedShell shell, VertexConsumer vertices) {
        switch (shell.kind()) {
            case INTERSTAGE -> SmoothTankMesh.bakeInterstage(shell, vertices);
            case FAIRING -> bakeShell(shell, sprite("fairing_shell"), vertices);
            case TANK -> bakeShell(shell, sprite("fuel_tank_paint"), vertices);
            case HEAT_SHIELD -> bakeHeatShield(shell.profile(), vertices);
            case NOSE_CONE -> NoseConeMesh.bake(shell, sprite("nose_cone_skin"), vertices);
        }
    }

    static void bakeHeatShield(RevolvedProfile profile, VertexConsumer vertices) {
        var cap = sprite("heat_shield");
        var skirt = sprite("heat_shield_skirt");
        var mesh = profile.mesh(0, 2 * Math.PI, false);
        double radius = profile.radius();
        int skirtStart = mesh.size() - RevolvedProfile.SECTORS;
        // Project tiles across the whole cap. Reverse the winding and normals for the exposed inside.
        for (int i = 0; i < skirtStart; i++) {
            var q = mesh.get(i);
            putCapVertex(vertices, cap, q.a(), 0, radius, 1);
            putCapVertex(vertices, cap, q.b(), 0, radius, 1);
            putCapVertex(vertices, cap, q.c(), 0, radius, 1);
            putCapVertex(vertices, cap, q.d(), 0, radius, 1);
            putCapVertex(vertices, cap, q.d(), 0, radius, -1);
            putCapVertex(vertices, cap, q.c(), 0, radius, -1);
            putCapVertex(vertices, cap, q.b(), 0, radius, -1);
            putCapVertex(vertices, cap, q.a(), 0, radius, -1);
        }
        int span = Mth.clamp((int) Math.round(RevolvedProfile.SECTORS / (Math.PI * radius)), 1, RevolvedProfile.SECTORS);
        for (int i = skirtStart; i < mesh.size(); i++) {
            var q = mesh.get(i);
            int sector = (i - skirtStart) % span;
            float u0 = skirt.getU((float) sector / span), u1 = skirt.getU((float) (sector + 1) / span);
            putLit(vertices, q.a(), u0, skirt.getV1(), -1, 1);
            putLit(vertices, q.b(), u0, skirt.getV0(), -1, 1);
            putLit(vertices, q.c(), u1, skirt.getV0(), -1, 1);
            putLit(vertices, q.d(), u1, skirt.getV1(), -1, 1);
            putLit(vertices, q.d(), u1, skirt.getV1(), -1, -1);
            putLit(vertices, q.c(), u1, skirt.getV0(), -1, -1);
            putLit(vertices, q.b(), u0, skirt.getV0(), -1, -1);
            putLit(vertices, q.a(), u0, skirt.getV1(), -1, -1);
        }
    }

    private static void bakeShell(RevolvedShell shell, TextureAtlasSprite sprite, VertexConsumer vertices) {
        var mesh = shell.mesh();
        boolean open = shell.kind() != Kind.TANK;
        double bottom = shell.profile().rings().getFirst().y();
        double top = shell.profile().rings().getLast().y();
        double trim = Math.min(0.1, (top - bottom) / 2);
        var bands = new Bands(bottom, bottom + trim, top - trim, top);
        int textureSpan = shell.kind() == Kind.FAIRING ? RevolvedProfile.SECTORS / 2 : SECTORS_PER_PANEL;
        for (int i = 0; i < mesh.size(); i++) {
            var quad = mesh.get(i);
            int sector = i % textureSpan;
            float u0 = sprite.getU((float) sector / textureSpan);
            float u1 = sprite.getU((float) (sector + 1) / textureSpan);
            var lowerLeft = quad.a();
            var lowerRight = quad.d();
            for (double split : new double[]{bands.lowerTrim(), bands.upperTrim()}) {
                if (split > lowerLeft.position().y() && split < quad.b().position().y()) {
                    var left = atHeight(lowerLeft, quad.b(), split);
                    var right = atHeight(lowerRight, quad.c(), split);
                    putQuad(vertices, sprite, bands, u0, u1, lowerLeft, left, right, lowerRight, open);
                    lowerLeft = left;
                    lowerRight = right;
                }
            }
            putQuad(vertices, sprite, bands, u0, u1, lowerLeft, quad.b(), quad.c(), lowerRight, open);
        }
    }

    static void bakeTank(ProceduralTank tank, VertexConsumer vertices) {
        var paint = sprite("fuel_tank_paint");
        var seam = sprite("fuel_tank_band");
        var cap = sprite("fuel_tank_cap");
        var mesh = tank.mesh();
        int tint = FastColor.ARGB32.multiply(0xFFE0E0E0, 0xFF000000 | tank.color().getTextureDiffuseColor());
        double axis = tank.axis();
        double height = tank.profile().height();
        for (int i = 0; i < RevolvedProfile.SECTORS; i++) {
            var quad = mesh.get(i);
            float u = (i % 4) / 4F;
            tankStrip(vertices, quad, paint, axis, u, 0, TANK_RIM, -1);
            double from = TANK_RIM;
            for (int metre = 1; metre + TANK_HALF_SEAM < height - TANK_RIM; metre++) {
                tankStrip(vertices, quad, paint, axis, u, from, metre - TANK_HALF_SEAM, tint);
                tankStrip(vertices, quad, seam, axis, u, metre - TANK_HALF_SEAM, metre + TANK_HALF_SEAM, -1);
                from = metre + TANK_HALF_SEAM;
            }
            tankStrip(vertices, quad, paint, axis, u, from, height - TANK_RIM, tint);
            tankStrip(vertices, quad, paint, axis, u, height - TANK_RIM, height, -1);
        }
        var rings = tank.profile().rings();
        for (int i = RevolvedProfile.SECTORS; i < mesh.size(); i++) {
            var quad = mesh.get(i);
            double radius = quad.a().normal().y() < 0 ? rings.getFirst().radius() : rings.getLast().radius();
            putCapVertex(vertices, cap, quad.a(), axis, radius, 1);
            putCapVertex(vertices, cap, quad.b(), axis, radius, 1);
            putCapVertex(vertices, cap, quad.c(), axis, radius, 1);
            putCapVertex(vertices, cap, quad.d(), axis, radius, 1);
        }
    }

    static TextureAtlasSprite sprite(String name) {
        var texture = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/" + name);
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
    }

    private static void tankStrip(VertexConsumer vertices, Quad quad, TextureAtlasSprite sprite, double axis,
            float u, double bottom, double top, int color) {
        float u0 = sprite.getU(u), u1 = sprite.getU(u + 0.25F);
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        put(vertices, atHeight(quad.a(), quad.b(), bottom), u0, v1, 1, axis, color, 0);
        put(vertices, atHeight(quad.a(), quad.b(), top), u0, v0, 1, axis, color, 0);
        put(vertices, atHeight(quad.d(), quad.c(), top), u1, v0, 1, axis, color, 0);
        put(vertices, atHeight(quad.d(), quad.c(), bottom), u1, v1, 1, axis, color, 0);
    }

    private static void putCapVertex(VertexConsumer vertices, TextureAtlasSprite sprite, Vertex vertex, double axis,
            double radius, int side) {
        float u = sprite.getU((float) (vertex.position().x() / (2 * radius) + 0.5));
        float v = sprite.getV((float) (vertex.position().z() / (2 * radius) + 0.5));
        put(vertices, vertex, u, v, side, axis, -1, 0);
    }

    static Vertex atHeight(Vertex a, Vertex b, double y) {
        return interpolate(a, b, (y - a.position().y()) / (b.position().y() - a.position().y()));
    }

    static Vertex interpolate(Vertex a, Vertex b, double t) {
        var normal = lerp(a.normal(), b.normal(), t);
        double length = Math.sqrt(normal.x() * normal.x() + normal.y() * normal.y() + normal.z() * normal.z());
        return new Vertex(lerp(a.position(), b.position(), t),
                new Point(normal.x() / length, normal.y() / length, normal.z() / length));
    }

    private static Point lerp(Point a, Point b, double t) {
        return new Point(Mth.lerp(t, a.x(), b.x()), Mth.lerp(t, a.y(), b.y()), Mth.lerp(t, a.z(), b.z()));
    }

    private static void putQuad(VertexConsumer buffer, TextureAtlasSprite sprite, Bands bands, float u0, float u1,
            Vertex a, Vertex b, Vertex c, Vertex d, boolean open) {
        float va = sprite.getV(bands.v(a.position().y()));
        float vb = sprite.getV(bands.v(b.position().y()));
        float vc = sprite.getV(bands.v(c.position().y()));
        float vd = sprite.getV(bands.v(d.position().y()));
        put(buffer, a, u0, va, 1);
        put(buffer, b, u0, vb, 1);
        put(buffer, c, u1, vc, 1);
        put(buffer, d, u1, vd, 1);
        if (open) {
            // Open ends expose the inside of the shell in the same culled render layer.
            put(buffer, d, u1, vd, -1);
            put(buffer, c, u1, vc, -1);
            put(buffer, b, u0, vb, -1);
            put(buffer, a, u0, va, -1);
        }
    }

    private static void put(VertexConsumer buffer, Vertex vertex, float u, float v, int side) {
        put(buffer, vertex, u, v, side, 0, -1, LightTexture.FULL_BRIGHT);
    }

    static void putLit(VertexConsumer buffer, Vertex vertex, float u, float v, int color, int side) {
        put(buffer, vertex, u, v, side, 0, color, 0);
    }

    private static void put(VertexConsumer buffer, Vertex vertex, float u, float v, int side, double axis, int color,
            int light) {
        var p = vertex.position();
        var normal = vertex.normal();
        buffer.addVertex((float) (p.x() + axis), (float) p.y(), (float) (p.z() + axis))
                .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(side * (float) normal.x(), side * (float) normal.y(), side * (float) normal.z());
    }

    private record Bands(double bottom, double lowerTrim, double upperTrim, double top) {
        float v(double y) {
            if (y >= upperTrim) {
                return (float) Mth.map(y, upperTrim, top, TRIM_V, 0);
            }
            if (y <= lowerTrim) {
                return (float) Mth.map(y, bottom, lowerTrim, 1, 1 - TRIM_V);
            }
            return (float) Mth.map(y, lowerTrim, upperTrim, 1 - TRIM_V, TRIM_V);
        }
    }
}
