package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.assembly.ShellDebris;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

final class ShellDebrisRenderer extends EntityRenderer<ShellDebris> {
    ShellDebrisRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(ShellDebris entity, float yaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        var shell = entity.shell();
        if (shell != null) {
            var center = entity.modelCenter();
            poses.pushPose();
            poses.mulPose(entity.rotation(partialTick));
            poses.translate(-center.x(), -center.y(), -center.z());
            PartMeshRenderer.renderShell(shell, poses, buffers, light);
            poses.popPose();
        }
    }

    @Override
    public boolean shouldRender(ShellDebris entity, Frustum frustum, double x, double y, double z) {
        var shell = entity.shell();
        return shell != null && entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox()
                .inflate(shell.profile().height() + shell.profile().radius()));
    }

    @Override
    public ResourceLocation getTextureLocation(ShellDebris entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
