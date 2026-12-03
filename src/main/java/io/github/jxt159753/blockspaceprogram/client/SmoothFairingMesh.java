package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothFairingHulls.Slice;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Cut;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import java.util.List;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The saved fairing skin uses the block atlas and leaves its separation faces open. */
final class SmoothFairingMesh {
    private static final int SECTORS_PER_TILE = 4;
    private static final double SECTOR_ANGLE = Math.TAU / RevolvedProfile.SECTORS;

    private SmoothFairingMesh() {}

    static void bake(List<Slice> slices, VertexConsumer vertices) {
        var panel = ShellMesh.sprite("fairing_panel");
        var skin = ShellMesh.sprite("nose_cone_skin");
        for (var slice : slices) {
            bakeProfile(slice.profile(), slice.cut(0), slice.axis(), panel, slice.color(),
                    slice.bottomCap(), slice.topCap(), vertices);
            slice.nose().ifPresent(nose -> bakeProfile(nose.profile(slice.width()), slice.cut(1),
                    slice.axis().add(0, 1, 0), skin, nose.appearance().color().getTextureDiffuseColor(),
                    false, false, vertices));
        }
    }

    private static void bakeProfile(RevolvedProfile profile, Cut cut, Vec3 origin, TextureAtlasSprite sprite, int color,
            boolean bottomCap, boolean topCap, VertexConsumer vertices) {
        double height = profile.height();
        double radius = profile.radius();
        boolean vertical = cut.axis() == RevolvedProfile.Axis.Y;
        double minimum = vertical ? 0 : -radius;
        double maximum = vertical ? height : radius;
        if (cut.positive() ? cut.coordinate() >= maximum : cut.coordinate() <= minimum) {
            return;
        }
        boolean whollyInside = cut.positive() ? cut.coordinate() <= minimum : cut.coordinate() >= maximum;
        var mesh = profile.mesh(0, Math.TAU, bottomCap || topCap);
        int wallFaces = (profile.rings().size() - 1) * RevolvedProfile.SECTORS;
        for (int index = 0; index < mesh.size(); index++) {
            boolean cap = index >= wallFaces;
            if (cap && !((index - wallFaces) % 2 == 0 ? bottomCap : topCap)) {
                continue;
            }
            var face = mesh.get(index);
            var polygon = whollyInside ? List.of(face.a(), face.b(), face.c(), face.d()) : cut.clip(face);
            int sector = index % RevolvedProfile.SECTORS;
            for (int i = 1; i + 1 < polygon.size(); i += 2) {
                put(vertices, polygon.getFirst(), origin, sprite, color, sector, height, radius, cap);
                put(vertices, polygon.get(i), origin, sprite, color, sector, height, radius, cap);
                put(vertices, polygon.get(i + 1), origin, sprite, color, sector, height, radius, cap);
                put(vertices, polygon.get(Math.min(i + 2, polygon.size() - 1)), origin, sprite, color,
                        sector, height, radius, cap);
            }
        }
    }

    private static void put(VertexConsumer vertices, Vertex vertex, Vec3 origin, TextureAtlasSprite sprite, int color,
            int sector, double height, double radius, boolean cap) {
        var point = vertex.position();
        double u = 0.5 + point.x() / (2 * radius);
        double v = 0.5 + point.z() / (2 * radius);
        if (!cap) {
            // Unwrap both lobes in the same angular frame so the texture meets at the seam.
            double middle = (sector + 0.5) * SECTOR_ANGLE;
            double angle = point.x() == 0 && point.z() == 0 ? middle : Math.atan2(point.z(), point.x());
            double fraction = 0.5 + Math.IEEEremainder(angle - middle, Math.TAU) / SECTOR_ANGLE;
            u = (sector % SECTORS_PER_TILE + Mth.clamp(fraction, 0, 1)) / SECTORS_PER_TILE;
            v = 1 - point.y() / height;
        }
        var translated = new RevolvedProfile.Point(point.x() + origin.x, point.y() + origin.y, point.z() + origin.z);
        ShellMesh.putLit(vertices, new Vertex(translated, vertex.normal()), sprite.getU((float) Mth.clamp(u, 0, 1)),
                sprite.getV((float) Mth.clamp(v, 0, 1)), 0xFF000000 | color, 1);
    }
}
