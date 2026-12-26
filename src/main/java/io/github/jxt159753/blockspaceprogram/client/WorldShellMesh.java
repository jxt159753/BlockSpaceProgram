package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;

/** A static block-atlas mesh. Position and light are supplied per draw, including in the Iris shadow pass. */
final class WorldShellMesh implements AutoCloseable {
    private final VertexBuffer buffer;
    private final int lightAttribute;

    WorldShellMesh(Consumer<VertexConsumer> bake) {
        try (var storage = new ByteBufferBuilder(4096)) {
            var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, Sheets.cutoutBlockSheet().format());
            bake.accept(vertices);
            try (var data = vertices.buildOrThrow()) {
                lightAttribute = data.drawState().format().getElements().indexOf(VertexFormatElement.UV2);
                buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                try {
                    buffer.upload(data);
                    // Light changes independently of the mesh. Set UV2 once for the whole draw.
                    GL30.glDisableVertexAttribArray(lightAttribute);
                } catch (RuntimeException error) {
                    buffer.close();
                    throw error;
                } finally {
                    VertexBuffer.unbind();
                }
            }
        }
    }

    @Override
    public void close() {
        buffer.close();
    }

    static final class Batch {
        private final Matrix4f view = new Matrix4f();
        private final Matrix4f localView = new Matrix4f();
        private @Nullable WorldShellMesh bound;
        private ShaderInstance shader;
        private Vec3 eye;
        private int previousLight;

        void render(PoseStack poses, Vec3 eye, Consumer<Batch> draw) {
            var type = Sheets.cutoutBlockSheet();
            type.setupRenderState();
            shader = RenderSystem.getShader();
            try {
                if (shader == null) {
                    return;
                }
                this.eye = eye;
                previousLight = -1;
                view.set(RenderSystem.getModelViewMatrix()).mul(poses.last().pose());
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, view, RenderSystem.getProjectionMatrix(),
                        Minecraft.getInstance().getWindow());
                shader.apply();
                draw.accept(this);
            } finally {
                VertexBuffer.unbind();
                if (bound != null) {
                    GL30.glVertexAttribI2i(bound.lightAttribute, 0, 0);
                    bound = null;
                }
                if (shader != null) {
                    shader.clear();
                    shader = null;
                }
                type.clearRenderState();
            }
        }

        void draw(WorldShellMesh mesh, Vec3 origin, int light) {
            localView.set(view).translate((float) (origin.x - eye.x), (float) (origin.y - eye.y),
                    (float) (origin.z - eye.z));
            if (shader.MODEL_VIEW_MATRIX != null) {
                shader.MODEL_VIEW_MATRIX.set(localView);
                shader.MODEL_VIEW_MATRIX.upload();
            }
            if (bound != mesh) {
                mesh.buffer.bind();
                bound = mesh;
            }
            if (previousLight != light) {
                GL30.glVertexAttribI2i(mesh.lightAttribute, light & 0xFFFF, light >>> 16);
                previousLight = light;
            }
            mesh.buffer.draw();
        }
    }
}
