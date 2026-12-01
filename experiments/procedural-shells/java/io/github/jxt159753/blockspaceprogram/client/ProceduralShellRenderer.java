package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShellDebris;
import io.github.jxt159753.blockspaceprogram.part.ProceduralPart;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

final class ProceduralShellRenderer {
    private static final Map<ProceduralPart, List<Quad>> MESHES = new WeakHashMap<>();

    private ProceduralShellRenderer() {}

    static void render(ProceduralPart shape, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var type = RenderType.entityCutoutNoCull(texture(shape));
        var buffer = buffers.getBuffer(type);
        var pose = poses.last();
        var mesh = MESHES.computeIfAbsent(shape,
                key -> key.profile().mesh(key.start(), key.span(), !key.isCover()));
        for (var quad : mesh) {
            vertex(buffer, pose, shape, quad.a(), 0, 1, light, overlay);
            vertex(buffer, pose, shape, quad.b(), 0, 0, light, overlay);
            vertex(buffer, pose, shape, quad.c(), 1, 0, light, overlay);
            vertex(buffer, pose, shape, quad.d(), 1, 1, light, overlay);
        }
    }

    private static ResourceLocation texture(ProceduralPart shape) {
        String name = switch (shape.kind()) {
            case INTERSTAGE -> "fuel_tank_band";
            case TANK -> "fuel_tank_paint";
            case FAIRING -> "fairing_panel";
        };
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "textures/block/" + name + ".png");
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, ProceduralPart shape, Vertex vertex,
            float u, float v, int light, int overlay) {
        var p = vertex.position();
        var n = vertex.normal();
        double center = shape.center();
        buffer.addVertex(pose, (float) (p.x() + center), (float) p.y(), (float) (p.z() + center))
                .setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
    }

    static final class DebrisRenderer extends EntityRenderer<ShellDebris> {
        DebrisRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(ShellDebris entity, float yaw, float partialTick, PoseStack poses,
                MultiBufferSource buffers, int light) {
            var shape = entity.shape();
            if (shape != null) {
                poses.pushPose();
                poses.mulPose(entity.rotation(partialTick));
                var center = entity.centerInModel();
                poses.translate(-center.x, -center.y, -center.z);
                ProceduralShellRenderer.render(shape, poses, buffers, light, OverlayTexture.NO_OVERLAY);
                poses.popPose();
            }
        }

        @Override
        public ResourceLocation getTextureLocation(ShellDebris entity) {
            var shape = entity.shape();
            return shape == null ? ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID,
                    "textures/block/fairing_panel.png") : texture(shape);
        }
    }
}