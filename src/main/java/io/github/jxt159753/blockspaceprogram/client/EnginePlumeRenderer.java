package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class EnginePlumeRenderer {
    static final double OUTLET_OFFSET = 0.008;
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
            "textures/effect/engine_plume.png");
    private static final RenderType TRANSLUCENT = RenderType.entityTranslucentEmissive(TEXTURE, false);
    private static final RenderType CUTOUT = RenderType.entityCutoutNoCull(TEXTURE);
    private static final int SIDES = 10;
    private static final float[] DISTANCE = {0, 0.22F, 0.60F, 1};
    private static final float[] AIR_RADIUS = {0.70F, 1, 0.72F, 0.02F};
    private static final float[] VACUUM_RADIUS = {0.70F, 1.14F, 1.76F, 2.55F};
    private static final int CHEMICAL_COLOR = 0xFFFFB264;
    private static final int ELECTRIC_COLOR = 0xFF7099DF;
    private static final int RCS_COLOR = 0xFFF0F5FF;

    private EnginePlumeRenderer() {}

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick, PoseStack poses,
            MultiBufferSource buffers) {
        var firing = ship.firingEngines();
        byte[] rcs = ship.rcsOpenings();
        float throttle = ship.throttle() * 0.01F;
        if ((firing.isEmpty() || throttle == 0) && rcs.length == 0) {
            return;
        }

        float density = Mth.clamp(ship.relativeAirDensity(), 0, 1);
        float time = ship.tickCount + partialTick;
        var buffer = buffers.getBuffer(BlockSpaceProgram.isIrisShaderPackInUse() ? CUTOUT : TRANSLUCENT);
        var pose = poses.last();
        int engineIndex = 0;
        int rcsIndex = 0;
        for (var node : design.nodes()) {
            float scale = node.part() == null ? 1 : node.part().scale();
            for (var engine : node.engines()) {
                int index = engineIndex++;
                if (throttle <= 0 || !firing.get(index)) {
                    continue;
                }
                float size = engineSize(scale, engine.performance().thrust());
                float length = engineLength(size, throttle, density, time, index);
                float radius = 0.34F * size * Mth.lerp(throttle, 0.60F, 1);
                int color = engine.electricPower() > 0 ? ELECTRIC_COLOR : CHEMICAL_COLOR;
                plume(buffer, pose, node, engine.outlet(), length, radius, density, color);
            }
            for (var thruster : node.rcs()) {
                int index = rcsIndex++;
                if (index >= rcs.length || rcs[index] == 0) {
                    continue;
                }
                float opening = (float) rcs[index] / AssembledShipEntity.RCS_MAX_OPENING;
                float length = 0.80F * scale * opening * flicker(time, index);
                float radius = scale * Mth.lerp(opening, 0.07F, 0.13F);
                plume(buffer, pose, node, thruster.outlet(), length, radius, 1, RCS_COLOR);
            }
        }
    }

    static float engineSize(float scale, double thrust) {
        return scale * Mth.clamp((float) Math.pow(thrust / 10_000, 0.25), 0.2F, 4);
    }

    static float engineLength(float size, float throttle, float density, float time, int index) {
        return 2 * size * throttle * Mth.lerp(density, 0.62F, 1) * flicker(time, index);
    }

    private static float flicker(float time, int index) {
        float phase = time * 0.94F + index * 2.39F;
        return 1 + 0.06F * Mth.sin(phase) + 0.025F * Mth.sin(phase * 1.71F);
    }

    private static void plume(VertexConsumer buffer, PoseStack.Pose pose, ShipDesign.Node node, PartEngine.Outlet outlet,
            float length, float radius, float density, int color) {
        var exhaust = node.pose().rotation().rotate(outlet.exhaust());
        var origin = node.point(outlet.point()).relative(exhaust, OUTLET_OFFSET);
        var axis = exhaust.step();
        var span = exhaust.getAxis().isVertical() ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        var rise = new Vector3f(axis).cross(span);
        var previous = new Vector3f(span);
        var next = new Vector3f();
        for (int side = 0; side < SIDES; side++) {
            float u = (float) side / SIDES;
            float nextU = (float) (side + 1) / SIDES;
            float angle = nextU * Mth.TWO_PI;
            next.set(span).mul(Mth.cos(angle)).fma(Mth.sin(angle), rise);
            for (int ring = 0; ring < DISTANCE.length - 1; ring++) {
                float near = DISTANCE[ring];
                float far = DISTANCE[ring + 1];
                float nearRadius = radius * Mth.lerp(density, VACUUM_RADIUS[ring], AIR_RADIUS[ring]);
                float farRadius = radius * Mth.lerp(density, VACUUM_RADIUS[ring + 1], AIR_RADIUS[ring + 1]);
                vertex(buffer, pose, origin, axis, previous, nearRadius, length * near, u, near, color);
                vertex(buffer, pose, origin, axis, next, nearRadius, length * near, nextU, near, color);
                vertex(buffer, pose, origin, axis, next, farRadius, length * far, nextU, far, color);
                vertex(buffer, pose, origin, axis, previous, farRadius, length * far, u, far, color);
            }
            previous.set(next);
        }
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 origin, Vector3f axis,
            Vector3f radial, float radius, float depth, float u, float v, int color) {
        buffer.addVertex(pose, (float) origin.x + axis.x * depth + radial.x * radius,
                (float) origin.y + axis.y * depth + radial.y * radius, (float) origin.z + axis.z * depth + radial.z * radius)
                .setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, radial.x, radial.y, radial.z);
    }
}
