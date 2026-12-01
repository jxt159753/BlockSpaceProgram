package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls.HullShell;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Transition;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankTrial;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.Nullable;

final class SmoothTankRender {
    private static final double RIM = 0.10;
    private static final double HALF_SEAM = 1.0 / 32;
    private static final Map<ShipDesign, HullVisuals> HULLS = new WeakHashMap<>();
    static Transition transition = SmoothTankTrial.TRANSITION;

    private SmoothTankRender() {}

    static HullVisuals hulls(ShipDesign design) {
        return HULLS.computeIfAbsent(design, layout -> {
            var shells = SmoothTankHulls.shells(layout);
            return new HullVisuals(shells, SmoothTankTrial.covered(shells.stream().map(HullShell::shell).toList()));
        });
    }

    static void renderHull(HullVisuals hulls, PoseStack poses, MultiBufferSource buffers, int light, @Nullable BitSet damaged) {
        for (var part : hulls.shells()) {
            if (damaged == null || !damaged.get(part.node())) {
                PartMeshRenderer.renderSmoothTank(part.shell(), transition, poses, buffers, light);
            }
        }
    }

    static void bake(Shell shell, Transition transition, VertexConsumer vertices) {
        var paint = ShellMesh.sprite("fuel_tank_paint");
        var seam = ShellMesh.sprite("fuel_tank_band");
        var cap = ShellMesh.sprite("fuel_tank_cap");
        var profile = shell.profile(transition);
        var mesh = profile.mesh(0, 2 * Math.PI, true);
        int wallQuads = mesh.size() - 2 * RevolvedProfile.SECTORS;
        for (int i = 0; i < wallQuads; i++) {
            var quad = mesh.get(i);
            double bottom = quad.a().position().y();
            double top = quad.b().position().y();
            float u = (i % 4) / 4F;
            if (bottom == top) {
                // The stepped comparison has a flat annulus at each change in width.
                double radius = profile.radiusAt(bottom);
                int normal = Math.hypot(quad.a().position().x(), quad.a().position().z())
                        > Math.hypot(quad.b().position().x(), quad.b().position().z()) ? 1 : -1;
                putCap(vertices, cap, quad, radius, normal);
                continue;
            }
            for (int layer = (int) Math.floor(bottom); layer < (int) Math.ceil(top); layer++) {
                boolean first = layer == 0;
                boolean last = layer == shell.layers().size() - 1;
                double from = layer + (first ? RIM : HALF_SEAM);
                double to = layer + 1 - (last ? RIM : HALF_SEAM);
                int tint = FastColor.ARGB32.multiply(0xFFE0E0E0, 0xFF000000 | shell.layers().get(layer).color());
                strip(vertices, quad, first ? paint : seam, u, layer, from, bottom, top, -1);
                strip(vertices, quad, paint, u, from, to, bottom, top, tint);
                strip(vertices, quad, last ? paint : seam, u, to, layer + 1, bottom, top, -1);
            }
        }
        for (int i = wallQuads; i < mesh.size(); i++) {
            var quad = mesh.get(i);
            boolean bottom = quad.a().normal().y() < 0;
            double radius = bottom ? profile.rings().getFirst().radius() : profile.rings().getLast().radius();
            putCap(vertices, cap, quad, radius, bottom ? -1 : 1);
        }
    }

    private static void strip(VertexConsumer vertices, Quad quad, TextureAtlasSprite sprite, float u,
            double from, double to, double bottom, double top, int color) {
        double y0 = Math.max(from, bottom), y1 = Math.min(to, top);
        if (y0 < y1) {
            ShellMesh.tankStrip(vertices, quad, sprite, 0, u, y0, y1, color);
        }
    }

    private static void putCap(VertexConsumer vertices, TextureAtlasSprite texture, Quad quad, double radius, int sign) {
        var normal = new RevolvedProfile.Point(0, sign, 0);
        ShellMesh.putCapVertex(vertices, texture, new RevolvedProfile.Vertex(quad.a().position(), normal), 0, radius);
        ShellMesh.putCapVertex(vertices, texture, new RevolvedProfile.Vertex(quad.b().position(), normal), 0, radius);
        ShellMesh.putCapVertex(vertices, texture, new RevolvedProfile.Vertex(quad.c().position(), normal), 0, radius);
        ShellMesh.putCapVertex(vertices, texture, new RevolvedProfile.Vertex(quad.d().position(), normal), 0, radius);
    }

    record HullVisuals(List<HullShell> shells, Set<BlockPos> covered) {}
}
