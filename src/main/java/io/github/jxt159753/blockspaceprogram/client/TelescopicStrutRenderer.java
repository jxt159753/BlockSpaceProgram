package io.github.jxt159753.blockspaceprogram.client;

import static io.github.jxt159753.blockspaceprogram.client.MetalTubeModel.tube;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Visual sleeves span the two interpolated cut faces without creating blocks or physics shapes. */
final class TelescopicStrutRenderer {
    private static final RenderType METAL = RenderType.entitySolid(
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "textures/entity/telescopic_strut.png"));

    private TelescopicStrutRenderer() {}

    static void render(AssembledShipEntity ship, ShipDesign design, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light) {
        if (ship.jointPlotId(1) == null) {
            return;
        }
        for (var link : design.links()) {
            var joint = link.joint();
            // Carriages slide in the plane. Only struts slide along the normal.
            if (joint == null || joint.performance().kind() != JointPerformance.Kind.LINEAR
                    || joint.axis().getAxis() != link.first().normal().getAxis()) {
                continue;
            }
            int base = (joint.firstIsBase() ? link.first() : link.second()).node();
            int active = (joint.firstIsBase() ? link.second() : link.first()).node();
            var start = SableShipRendering.local(ship, base, partialTick, joint.origin());
            var end = SableShipRendering.local(ship, active, partialTick, joint.origin());
            var direction = SableShipRendering.local(ship, base, partialTick, joint.origin().relative(joint.axis(), 1));
            double length = joint.performance().clampTarget(end.subtract(start).dot(direction.subtract(start)));
            if (length < 0.001) {
                continue;
            }
            var vertices = buffers.getBuffer(METAL);
            int brightness = SableShipRendering.partLight(ship, design.nodes().get(base), base, partialTick, light);
            var axis = Vec3.atLowerCornerOf(joint.axis().getNormal());
            poses.pushPose();
            SableShipRendering.transform(ship, base, partialTick, poses);
            for (var block : joint.blocks()) {
                var center = Vec3.atCenterOf(block);
                // Parallel struts may be mounted on either side of the cut.
                boolean reversed = center.subtract(joint.origin()).dot(axis) > 0;
                var origin = center.relative(joint.axis(), reversed ? length - 0.5 : 0.5);
                draw(vertices, poses.last(), origin, reversed ? axis.scale(-1) : axis, length, brightness);
            }
            poses.popPose();
        }
    }

    private static void draw(VertexConsumer vertices, PoseStack.Pose pose, Vec3 origin, Vec3 axis, double length, int light) {
        double section = length / 3;
        double collar = Math.min(0.09, section * 0.25);
        for (int i = 0; i < 3; i++) {
            var start = origin.add(axis.scale(i * section));
            double radius = 0.24 - i * 0.05;
            tube(vertices, pose, start, axis, section - collar, radius, i, light);
            tube(vertices, pose, start.add(axis.scale(section - collar)), axis, collar, radius + 0.025, i + 3, light);
        }
    }
}
