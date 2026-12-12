package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Capped tubes for landing legs and telescopic struts. The texture contains six horizontal material bands. */
final class MetalTubeModel {
    private static final int SIDES = 12;
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private MetalTubeModel() {}

    static void tube(VertexConsumer vertices, PoseStack.Pose pose, Vec3 base, Vec3 axis,
            double length, double radius, int material, int light) {
        if (length <= 1.0e-6) {
            return;
        }
        Vec3 across = axis.cross(Math.abs(axis.y) < 0.9 ? UP : EAST).normalize();
        Vec3 around = axis.cross(across);
        Vec3 top = base.add(axis.scale(length));
        float v0 = (material * 8 + 0.5F) / 48;
        float v1 = (material * 8 + 7.5F) / 48;
        float centerV = (v0 + v1) * 0.5F;
        Vec3 underside = axis.scale(-1);
        for (int side = 0; side < SIDES; side++) {
            double angle = side * (2 * Math.PI / SIDES);
            double next = (side + 1) * (2 * Math.PI / SIDES);
            Vec3 normal = across.scale(Math.cos(angle)).add(around.scale(Math.sin(angle)));
            Vec3 nextNormal = across.scale(Math.cos(next)).add(around.scale(Math.sin(next)));
            Vec3 a = normal.scale(radius);
            Vec3 b = nextNormal.scale(radius);
            float u0 = (float) side / SIDES;
            float u1 = (float) (side + 1) / SIDES;
            vertex(vertices, pose, base.add(a), normal, u0, v0, light);
            vertex(vertices, pose, base.add(b), nextNormal, u1, v0, light);
            vertex(vertices, pose, top.add(b), nextNormal, u1, v1, light);
            vertex(vertices, pose, top.add(a), normal, u0, v1, light);
            vertex(vertices, pose, base, underside, 0.5F, centerV, light);
            vertex(vertices, pose, base.add(b), underside, capU(next), capV(centerV, next), light);
            vertex(vertices, pose, base.add(a), underside, capU(angle), capV(centerV, angle), light);
            vertex(vertices, pose, base, underside, 0.5F, centerV, light);
            vertex(vertices, pose, top, axis, 0.5F, centerV, light);
            vertex(vertices, pose, top.add(a), axis, capU(angle), capV(centerV, angle), light);
            vertex(vertices, pose, top.add(b), axis, capU(next), capV(centerV, next), light);
            vertex(vertices, pose, top, axis, 0.5F, centerV, light);
        }
    }

    private static float capU(double angle) {
        return (float) (0.5 + 0.45 * Math.cos(angle));
    }

    private static float capV(float center, double angle) {
        return center + (float) (0.065 * Math.sin(angle));
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec3 point, Vec3 normal, float u, float v, int light) {
        consumer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(0xFFFFFFFF)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
}
