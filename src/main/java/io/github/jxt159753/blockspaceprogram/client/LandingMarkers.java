package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Unlit, depth-tested world-space guides for the local crew, including the remote pilot. */
final class LandingMarkers {
    private static final int SEGMENTS = 48;

    private LandingMarkers() {}

    static void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        if (game.player == null || !(game.player.getVehicle() instanceof AssembledShipEntity ship)) return;
        var report = ship.landingReport();
        if (report == null) return;
        var camera = event.getCamera().getPosition();
        var wrapping = WorldWrapping.in(ship.level());
        double range = game.options.getEffectiveRenderDistance() * 16.0;
        var buffers = game.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        var poses = event.getPoseStack();
        draw(poses, lines, wrapping.delta(camera, report.impact()), range, 2, 0xFFFF8C1A);
        if (report.target() != null) {
            draw(poses, lines, wrapping.delta(camera, report.target()), range, 3, 0xFF3CDC78);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void draw(PoseStack poses, VertexConsumer lines, Vec3 relative, double range, int radius, int color) {
        if (relative.lengthSqr() > range * range) return;
        poses.pushPose();
        poses.translate(relative.x, relative.y + 0.04, relative.z);
        var pose = poses.last();
        lines.addVertex(pose, 0, 0, 0).setColor(color).setNormal(pose, 0, 1, 0);
        lines.addVertex(pose, 0, 30, 0).setColor(color).setNormal(pose, 0, 1, 0);
        float x = radius, z = 0;
        for (int i = 1; i <= SEGMENTS; ++i) {
            double angle = i * 2 * Math.PI / SEGMENTS;
            float nextX = (float) (radius * Math.cos(angle));
            float nextZ = (float) (radius * Math.sin(angle));
            float length = (float) Math.hypot(nextX - x, nextZ - z);
            float dx = (nextX - x) / length, dz = (nextZ - z) / length;
            lines.addVertex(pose, x, 0, z).setColor(color).setNormal(pose, dx, 0, dz);
            lines.addVertex(pose, nextX, 0, nextZ).setColor(color).setNormal(pose, dx, 0, dz);
            x = nextX;
            z = nextZ;
        }
        poses.popPose();
    }
}
