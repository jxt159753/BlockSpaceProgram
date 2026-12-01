package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Bakes the shell into the same lit block-atlas mesh used by installed parts. */
final class ShellMesh {
    private static final int SECTORS_PER_PANEL = RevolvedProfile.SECTORS / 16;
    private static final float TRIM_V = 2F / 32;

    private ShellMesh() {}

    static void bake(RevolvedShell shell, VertexConsumer vertices) {
        var texture = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "block/" + switch (shell.kind()) {
            case INTERSTAGE -> "interstage_shell";
            case FAIRING -> "fairing_shell";
            case TANK -> "fuel_tank_paint";
        });
        var sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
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

    private static Vertex atHeight(Vertex a, Vertex b, double y) {
        double t = (y - a.position().y()) / (b.position().y() - a.position().y());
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
        var p = vertex.position();
        var normal = vertex.normal();
        buffer.addVertex((float) p.x(), (float) p.y(), (float) p.z())
                .setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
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
