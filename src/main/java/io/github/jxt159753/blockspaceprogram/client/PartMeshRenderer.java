package io.github.jxt159753.blockspaceprogram.client;

import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class PartMeshRenderer {
    private static final ResourceLocation GENERIC_MODEL =
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "part/generic");
    private static final int CACHE_BUDGET = 16 * 1024 * 1024;
    private static final VertexFormat FORMAT = DefaultVertexFormat.NEW_ENTITY;
    private static final VertexFormat IRIS_BAKE_FORMAT = copyEntityFormat();
    private static final int STRIDE = FORMAT.getVertexSize();
    private static final int COLOR_OFFSET = FORMAT.getOffset(VertexFormatElement.COLOR);
    private static final int UV_OFFSET = FORMAT.getOffset(VertexFormatElement.UV0);
    private static final int LIGHT_OFFSET = FORMAT.getOffset(VertexFormatElement.UV2);
    private static final int NORMAL_OFFSET = FORMAT.getOffset(VertexFormatElement.NORMAL);
    private static final RenderType PLACEMENT_PREVIEW = RenderType.create("bsp_assembly_placement_preview",
            FORMAT, VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                    .setTextureState(RenderStateShard.BLOCK_SHEET)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final RenderType VIEWPORT_CUTOUT = viewportType("bsp_assembly_cutout", false);
    private static final RenderType VIEWPORT_TRANSLUCENT = viewportType("bsp_assembly_translucent", true);
    private static final Matrix4f IDENTITY_POSE = new Matrix4f();
    private static final Matrix3f IDENTITY_NORMAL = new Matrix3f();

    private static final Map<Object, Mesh> MESHES = new LinkedHashMap<>(16, 0.75F, true);
    private static final Map<ShipDesign, SmoothTankHulls.Layout> TANK_LAYOUTS =
            CacheBuilder.newBuilder().weakKeys().<ShipDesign, SmoothTankHulls.Layout>build().asMap();
    private static long cachedBytes;
    private static ShaderInstance cutoutShader;
    private static ShaderInstance viewportShader;

    private PartMeshRenderer() {
    }

    /** Draws an installed part. The caller positions and orients the pose at the part's minimum corner. */
    public static void render(Part part, PoseStack poses, MultiBufferSource buffers, int light) {
        renderMesh(getMesh(part), poses, buffers, light);
    }

    static void renderViewportBlocks(PartBlockView view, List<HullBlock> blocks, Object meshKey, PoseStack poses,
            MultiBufferSource buffers, int style, ViewportPass pass) {
        var mesh = getMesh(meshKey, blocks.size(), (cutout, translucent) -> bakeBlocks(view, blocks, cutout, translucent));
        renderViewportMesh(mesh, poses, buffers, LightTexture.FULL_BRIGHT, style, pass);
    }

    static void renderViewportPart(ShipDesign.Node node, PoseStack poses, MultiBufferSource buffers, int style,
            ViewportPass pass) {
        var mesh = node.shell() == null ? getMesh(node.part()) : shellMesh(node.shell());
        renderViewportMesh(mesh, poses, buffers, LightTexture.FULL_BRIGHT, style, pass);
    }

    static boolean renderBlockPreview(BlockState state, PoseStack poses, MultiBufferSource buffers, int tint) {
        var mesh = getMesh(state, 1, (cutout, translucent) -> {
            var blocks = List.of(new HullBlock(BlockPos.ZERO, state));
            bakeBlocks(new PartBlockView(blocks, 0, 1), blocks, cutout, translucent);
        });
        drawBuffered(mesh.cutout(), PLACEMENT_PREVIEW, poses.last(), buffers, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, tint);
        drawBuffered(mesh.translucent(), PLACEMENT_PREVIEW, poses.last(), buffers, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, tint);
        return mesh.cutout().length != 0 || mesh.translucent().length != 0;
    }

    static void renderHull(ShipDesign design, PoseStack poses, MultiBufferSource buffers, int light) {
        var tanks = smoothTanks(design);
        renderMesh(hullMesh(design, tanks.covered()), poses, buffers, light);
        renderSmoothTanks(tanks, poses, buffers, node -> light);
    }

    static SmoothTankHulls.Layout smoothTanks(ShipDesign design) {
        return TANK_LAYOUTS.computeIfAbsent(design, SmoothTankHulls::layout);
    }

    static void renderHullPreview(ShipDesign design, PoseStack poses, MultiBufferSource buffers, int tint) {
        var tanks = smoothTanks(design);
        drawPreview(hullMesh(design, tanks.covered()), poses, buffers, tint);
        for (var tank : tanks.shells()) {
            var shell = tank.shell();
            poses.pushPose();
            poses.translate(shell.axis().x(), shell.baseY(), shell.axis().z());
            drawPreview(smoothTankMesh(shell), poses, buffers, tint);
            poses.popPose();
        }
    }

    static void renderSmoothTanks(SmoothTankHulls.Layout tanks, PoseStack poses, MultiBufferSource buffers,
            IntUnaryOperator light) {
        renderSmoothTanks(tanks, poses, buffers, light, node -> 0, ViewportPass.NORMAL);
    }

    static void renderViewportSmoothTanks(SmoothTankHulls.Layout tanks, PoseStack poses, MultiBufferSource buffers,
            IntUnaryOperator style, ViewportPass pass) {
        renderSmoothTanks(tanks, poses, buffers, node -> LightTexture.FULL_BRIGHT, style, pass);
    }

    private static void renderSmoothTanks(SmoothTankHulls.Layout tanks, PoseStack poses, MultiBufferSource buffers,
            IntUnaryOperator light, IntUnaryOperator style, ViewportPass pass) {
        for (var tank : tanks.shells()) {
            var shell = tank.shell();
            poses.pushPose();
            poses.translate(shell.axis().x(), shell.baseY(), shell.axis().z());
            renderViewportMesh(smoothTankMesh(shell), poses, buffers, light.applyAsInt(tank.node()),
                    style.applyAsInt(tank.node()), pass);
            poses.popPose();
        }
    }

    static void renderSmoothTank(Shell shell, PoseStack poses, MultiBufferSource buffers, int light) {
        // The tank sprites are opaque. This path writes depth and keeps the Iris entity lightmap.
        renderMesh(smoothTankMesh(shell), poses, buffers, light);
    }

    private static Mesh smoothTankMesh(Shell shell) {
        return getMesh(shell, 0, (cutout, translucent) -> SmoothTankMesh.bake(shell, cutout));
    }

    static HandoffHull bakeHandoffHull(ShipDesign design) {
        var blocks = new ArrayList<HullBlock>(design.hullBlockCount());
        int[] ends = new int[design.nodes().size()];
        var covered = smoothTanks(design).covered();
        for (int index = 0; index < ends.length; index++) {
            addHullBlocks(design.nodes().get(index), blocks, covered);
            ends[index] = blocks.size();
        }
        // Keep neighbors across node boundaries for face culling and connected models.
        var view = hullView(design, blocks);
        var meshes = new ArrayList<HandoffHullNode>();
        int start = 0;
        for (int index = 0; index < ends.length; index++) {
            int end = ends[index];
            if (end > start) {
                var nodeBlocks = blocks.subList(start, end);
                var mesh = bake(nodeBlocks.size(), (cutout, translucent) ->
                        bakeBlocks(view, nodeBlocks, BlockPos.ZERO, 1.0F, true, cutout, translucent), false);
                meshes.add(new HandoffHullNode(index, mesh.cutout(), mesh.translucent()));
            }
            start = end;
        }
        return new HandoffHull(meshes);
    }

    private static Mesh hullMesh(ShipDesign design, Set<BlockPos> covered) {
        return getMesh(design, design.hullBlockCount(), (cutout, translucent) -> {
            var blocks = new ArrayList<HullBlock>();
            for (var node : design.nodes()) {
                addHullBlocks(node, blocks, covered);
            }
            bakeBlocks(hullView(design, blocks), blocks, cutout, translucent);
        });
    }

    private static void addHullBlocks(ShipDesign.Node node, List<HullBlock> blocks, Set<BlockPos> covered) {
        if (node.hull() != null) {
            var origin = BlockPos.containing(node.pose().position());
            node.hull().forEachBlock((pos, state) -> {
                var cell = origin.offset(pos);
                if (!covered.contains(cell)) {
                    blocks.add(new HullBlock(cell, state));
                }
            });
        }
    }

    private static PartBlockView hullView(ShipDesign design, List<HullBlock> blocks) {
        var bounds = design.bounds();
        int minY = Mth.floor(bounds.minY);
        return new PartBlockView(blocks, minY, Mth.ceil(bounds.maxY) - minY);
    }

    static void renderShell(RevolvedShell shell, PoseStack poses, MultiBufferSource buffers, int light) {
        renderMesh(shellMesh(shell), poses, buffers, light);
    }

    static void renderShellPreview(RevolvedShell shell, PoseStack poses, MultiBufferSource buffers, int tint) {
        drawPreview(shellMesh(shell), poses, buffers, tint);
    }

    private static Mesh shellMesh(RevolvedShell shell) {
        return getMesh(shell, 0, (cutout, translucent) -> ShellMesh.bake(shell, cutout));
    }

    private static void renderMesh(Mesh mesh, PoseStack poses, MultiBufferSource buffers, int light) {
        if (mesh.cutoutBuffer() != null && !BlockSpaceProgram.isIrisShaderPackInUse()) {
            drawCutout(mesh.cutoutBuffer(), poses.last(), light, cutoutShader);
        } else {
            drawBuffered(mesh.cutout(), Sheets.cutoutBlockSheet(), poses.last(), buffers, light, OverlayTexture.NO_OVERLAY, -1);
        }
        drawBuffered(mesh.translucent(), Sheets.translucentCullBlockSheet(), poses.last(), buffers, light, OverlayTexture.NO_OVERLAY, -1);
    }

    private static void renderViewportMesh(Mesh mesh, PoseStack poses, MultiBufferSource buffers, int light,
            int style, ViewportPass pass) {
        switch (pass) {
            case NORMAL -> renderMesh(mesh, poses, buffers, light);
            case CUTOUT -> {
                if (mesh.cutoutBuffer() != null && !BlockSpaceProgram.isIrisShaderPackInUse()) {
                    viewportShader.safeGetUniform("PartViewportStyle").set(style);
                    drawCutout(mesh.cutoutBuffer(), poses.last(), light, viewportShader);
                } else {
                    drawBuffered(mesh.cutout(), VIEWPORT_CUTOUT, poses.last(), buffers, light, style, -1);
                }
            }
            case TRANSLUCENT -> drawBuffered(mesh.translucent(), VIEWPORT_TRANSLUCENT, poses.last(), buffers, light, style, -1);
        }
    }

    private static RenderType viewportType(String name, boolean translucent) {
        return RenderType.create(name, FORMAT, VertexFormat.Mode.QUADS, 1536, false, translucent,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(PartMeshRenderer::bufferedViewportShader))
                        .setTextureState(RenderStateShard.BLOCK_SHEET)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setTransparencyState(translucent ? RenderStateShard.TRANSLUCENT_TRANSPARENCY
                                : RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(translucent ? RenderStateShard.CULL : RenderStateShard.NO_CULL)
                        .setWriteMaskState(translucent ? RenderStateShard.COLOR_WRITE : RenderStateShard.COLOR_DEPTH_WRITE)
                        .createCompositeState(false));
    }

    private static ShaderInstance bufferedViewportShader() {
        // The buffered path has already applied the pose and light and carries the style in UV1.
        viewportShader.safeGetUniform("PartPose").set(IDENTITY_POSE);
        viewportShader.safeGetUniform("PartNormal").set(IDENTITY_NORMAL);
        viewportShader.safeGetUniform("PartLight").set(0, 0);
        viewportShader.safeGetUniform("PartViewportStyle").set(-1);
        return viewportShader;
    }

    enum ViewportPass { NORMAL, CUTOUT, TRANSLUCENT }

    static void renderPreview(Part part, PoseStack poses, MultiBufferSource buffers, int tint) {
        drawPreview(getMesh(part), poses, buffers, tint);
    }

    static BlockPreview bakeBlockPreview(BlockAndTintGetter view, BlockPos origin, Map<BlockPos, BlockState> changes) {
        var blocks = changes.entrySet().stream()
                .map(entry -> new HullBlock(entry.getKey(), entry.getValue())).toList();
        // Offset the surface of the ghost so it is visible over the original block.
        var mesh = bake(blocks.size(), (cutout, translucent) ->
                bakeBlocks(view, blocks, origin, 1.004F, false, cutout, translucent), false);
        return new BlockPreview(origin, mesh);
    }

    private static void drawPreview(Mesh mesh, PoseStack poses, MultiBufferSource buffers, int tint) {
        drawBuffered(mesh.cutout(), PLACEMENT_PREVIEW, poses.last(), buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint);
        drawBuffered(mesh.translucent(), PLACEMENT_PREVIEW, poses.last(), buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint);
    }

    static void renderItem(@Nullable Part part, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var size = part == null ? new Vec3(1, 1, 1) : part.modelSize();
        Mesh mesh = part == null ? displayMesh(GENERIC_MODEL, size) : getMesh(part);
        float fit = (float) (1.0 / Math.max(1.0, Math.max(size.x, Math.max(size.y, size.z))));
        poses.pushPose();
        poses.translate((1 - size.x * fit) / 2, (1 - size.y * fit) / 2, (1 - size.z * fit) / 2);
        poses.scale(fit, fit, fit);
        drawBuffered(mesh.cutout(), Sheets.cutoutBlockSheet(), poses.last(), buffers, light, overlay, -1);
        drawBuffered(mesh.translucent(), Sheets.translucentCullBlockSheet(), poses.last(), buffers, light, overlay, -1);
        poses.popPose();
    }

    static void setCutoutShader(ShaderInstance shader) {
        cutoutShader = shader;
    }

    static void setViewportShader(ShaderInstance shader) {
        viewportShader = shader;
    }

    static void clear() {
        MESHES.values().forEach(Mesh::close);
        MESHES.clear();
        cachedBytes = 0;
    }

    private static Mesh getMesh(Part part) {
        if (part.proceduralTank().isPresent()) {
            var tank = part.proceduralTank().get();
            return getMesh(tank, 0, (cutout, translucent) -> ShellMesh.bakeTank(tank, cutout));
        }
        return displayMesh(part.displayModel().orElse(GENERIC_MODEL), part.modelSize());
    }

    private static Mesh displayMesh(ResourceLocation model, Vec3 size) {
        return getMesh(new DisplayMeshKey(model, size), 0, (cutout, translucent) ->
                bakeDisplayModel(model, size, new PoseStack(), cutout, translucent));
    }

    private static Mesh getMesh(Object key, int blockCount, BiConsumer<VertexConsumer, VertexConsumer> tessellate) {
        Mesh mesh = MESHES.get(key);
        if (mesh != null) {
            return mesh;
        }

        mesh = bake(blockCount, tessellate, true);
        if (mesh.bytes() <= CACHE_BUDGET) {
            var oldest = MESHES.values().iterator();
            while (cachedBytes + mesh.bytes() > CACHE_BUDGET) {
                Mesh evicted = oldest.next();
                oldest.remove();
                cachedBytes -= evicted.bytes();
                evicted.close();
            }
            MESHES.put(key, mesh);
            cachedBytes += mesh.bytes();
        }
        return mesh;
    }

    private static Mesh bake(int blockCount, BiConsumer<VertexConsumer, VertexConsumer> tessellate, boolean uploadCutout) {
        VertexFormat bakeFormat = BlockSpaceProgram.isIrisShaderPackInUse() ? IRIS_BAKE_FORMAT : FORMAT;
        try (ByteBufferBuilder cutoutStorage = new ByteBufferBuilder(4096);
                ByteBufferBuilder translucentStorage = new ByteBufferBuilder(4096)) {
            var cutout = new BufferBuilder(cutoutStorage, VertexFormat.Mode.QUADS, bakeFormat);
            var translucent = new BufferBuilder(translucentStorage, VertexFormat.Mode.QUADS, bakeFormat);
            tessellate.accept(cutout, translucent);

            try (MeshData cutoutData = cutout.build(); MeshData translucentData = translucent.build()) {
                byte[] cutoutVertices = copyVertices(cutoutData);
                byte[] translucentVertices = copyVertices(translucentData);
                // Count retained vertex bytes on both sides of the upload and allow for each cache key and buffer object.
                long bytes = (long) cutoutVertices.length + translucentVertices.length + 512 + 64L * blockCount;
                VertexBuffer cutoutBuffer = null;
                if (uploadCutout && cutoutData != null && bytes + cutoutVertices.length <= CACHE_BUDGET) {
                    cutoutBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                    cutoutBuffer.bind();
                    try {
                        cutoutBuffer.upload(cutoutData);
                    } catch (RuntimeException e) {
                        cutoutBuffer.close();
                        throw e;
                    } finally {
                        VertexBuffer.unbind();
                    }
                    bytes += cutoutVertices.length;
                }
                return new Mesh(cutoutVertices, translucentVertices, cutoutBuffer, bytes);
            }
        }
    }

    private static void bakeBlocks(PartBlockView view, List<HullBlock> blocks,
            VertexConsumer cutout, VertexConsumer translucent) {
        bakeBlocks(view, blocks, BlockPos.ZERO, 1.0F, false, cutout, translucent);
    }

    private static void bakeBlocks(BlockAndTintGetter view, List<HullBlock> blocks, BlockPos origin, float scale,
            boolean animatedPanels, VertexConsumer cutout, VertexConsumer translucent) {
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        PoseStack poses = new PoseStack();
        RandomSource random = RandomSource.create();
        double offset = (1.0 - scale) / 2.0;
        for (HullBlock block : blocks) {
            var state = block.state();
            if (state.getRenderShape() != RenderShape.MODEL) {
                continue;
            }
            var pos = block.pos();
            var model = dispatcher.getBlockModel(state);
            var data = animatedPanels && model instanceof SolarPanelBlockModel ? SolarPanelBlockModel.ANIMATED_PANEL
                    : animatedPanels && model instanceof GridFinBlockModel ? GridFinBlockModel.ANIMATED_FIN
                    : model.getModelData(view, pos, state, ModelData.EMPTY);
            random.setSeed(state.getSeed(pos));
            poses.pushPose();
            poses.translate(pos.getX() - origin.getX() + offset, pos.getY() - origin.getY() + offset, pos.getZ() - origin.getZ() + offset);
            poses.scale(scale, scale, scale);
            for (RenderType layer : model.getRenderTypes(state, random, data)) {
                var target = layer == RenderType.translucent() ? translucent : cutout;
                dispatcher.renderBatched(state, pos, view, poses, target, true, random, data, layer);
            }
            poses.popPose();
        }
    }

    private static void bakeDisplayModel(ResourceLocation id, Vec3 size, PoseStack poses,
            VertexConsumer cutout, VertexConsumer translucent) {
        var game = Minecraft.getInstance();
        var model = game.getModelManager().getModel(ModelResourceLocation.standalone(id));
        var renderer = game.getBlockRenderer().getModelRenderer();
        var state = Blocks.BARRIER.defaultBlockState();
        poses.scale((float) size.x, (float) size.y, (float) size.z);
        for (RenderType layer : model.getRenderTypes(state, RandomSource.create(0), ModelData.EMPTY)) {
            var target = layer == RenderType.translucent() ? translucent : cutout;
            renderer.renderModel(poses.last(), target, state, model, 1, 1, 1, 0,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, layer);
        }
    }

    private static VertexFormat copyEntityFormat() {
        // Iris extends NEW_ENTITY buffers while shaders are active. Keep the vanilla layout in the mesh cache.
        var builder = VertexFormat.builder();
        FORMAT.getElementMapping().forEach(builder::add);
        return builder.padding(1).build();
    }

    private static byte[] copyVertices(@Nullable MeshData data) {
        if (data == null) {
            return new byte[0];
        }
        ByteBuffer buffer = data.vertexBuffer();
        byte[] vertices = new byte[buffer.remaining()];
        buffer.get(vertices);
        return vertices;
    }

    private static void drawCutout(VertexBuffer buffer, PoseStack.Pose pose, int light, ShaderInstance shader) {
        RenderType type = Sheets.cutoutBlockSheet();
        type.setupRenderState();
        try {
            shader.safeGetUniform("PartPose").set(pose.pose());
            shader.safeGetUniform("PartNormal").set(pose.normal());
            shader.safeGetUniform("PartLight").set(light & 0xFFFF, light >>> 16);
            buffer.bind();
            buffer.drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), shader);
        } finally {
            VertexBuffer.unbind();
            type.clearRenderState();
        }
    }

    private static void drawBuffered(byte[] vertices, RenderType type, PoseStack.Pose pose, MultiBufferSource buffers,
            int light, int overlay, int tint) {
        if (vertices.length == 0) {
            return;
        }
        ByteBuffer data = ByteBuffer.wrap(vertices).order(ByteOrder.nativeOrder());
        VertexConsumer consumer = buffers.getBuffer(type);
        Vector3f pos = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int i = 0; i < vertices.length; i += STRIDE) {
            pose.pose().transformPosition(data.getFloat(i), data.getFloat(i + 4), data.getFloat(i + 8), pos);
            int rgba = i + COLOR_OFFSET;
            int color = FastColor.ARGB32.color(vertices[rgba + 3] & 255,
                    vertices[rgba] & 255, vertices[rgba + 1] & 255, vertices[rgba + 2] & 255);
            if (tint != -1) {
                color = FastColor.ARGB32.multiply(color, tint);
            }
            int uv = i + UV_OFFSET;
            int bakedLight = i + LIGHT_OFFSET;
            int blockLight = Math.max(light & 0xFFFF, data.getShort(bakedLight) & 0xFFFF);
            int skyLight = Math.max(light >>> 16, data.getShort(bakedLight + 2) & 0xFFFF);
            int n = i + NORMAL_OFFSET;
            pose.transformNormal(vertices[n] / 127.0F, vertices[n + 1] / 127.0F, vertices[n + 2] / 127.0F, normal);
            consumer.addVertex(pos.x(), pos.y(), pos.z(), color, data.getFloat(uv), data.getFloat(uv + 4),
                    overlay, skyLight << 16 | blockLight, normal.x(), normal.y(), normal.z());
        }
    }

    private record DisplayMeshKey(ResourceLocation model, Vec3 size) {
    }

    record HandoffHull(List<HandoffHullNode> nodes) {
        void render(PoseStack poses, MultiBufferSource.BufferSource buffers, int[] lights,
                java.util.function.IntConsumer transform) {
            // The real hull uses terrain shaders, which don't apply the entity lighting rig.
            for (var node : nodes) {
                poses.pushPose();
                transform.accept(node.index());
                drawBuffered(node.cutout(), RenderType.cutoutMipped(), poses.last(), buffers,
                        lights[node.index()], OverlayTexture.NO_OVERLAY, -1);
                poses.popPose();
            }
            endTerrainBatch(buffers, RenderType.cutoutMipped(), GameRenderer.getRendertypeCutoutMippedShader());
            if (!BlockSpaceProgram.isIrisShadowPass()) {
                for (var node : nodes) {
                    poses.pushPose();
                    transform.accept(node.index());
                    drawBuffered(node.translucent(), RenderType.translucent(), poses.last(), buffers,
                            lights[node.index()], OverlayTexture.NO_OVERLAY, -1);
                    poses.popPose();
                }
                endTerrainBatch(buffers, RenderType.translucent(), GameRenderer.getRendertypeTranslucentShader());
            }
        }

        private static void endTerrainBatch(MultiBufferSource.BufferSource buffers, RenderType type,
                @Nullable ShaderInstance shader) {
            // Sable normally enables directional shading while drawing its plots.
            var directional = shader == null || BlockSpaceProgram.isIrisShaderPackInUse()
                    ? null : shader.getUniform("SableEnableNormalLighting");
            if (directional == null) {
                buffers.endBatch(type);
                return;
            }
            directional.set(1.0F);
            try {
                buffers.endBatch(type);
            } finally {
                directional.set(0.0F);
            }
        }
    }

    private record HandoffHullNode(int index, byte[] cutout, byte[] translucent) {}

    record BlockPreview(BlockPos origin, Mesh mesh) {
        void render(PoseStack poses, MultiBufferSource buffers, Vec3 camera) {
            poses.pushPose();
            poses.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
            drawPreview(mesh, poses, buffers, 0x99FFFFFF);
            poses.popPose();
        }
    }

    private record Mesh(byte[] cutout, byte[] translucent, @Nullable VertexBuffer cutoutBuffer, long bytes) {
        private void close() {
            if (cutoutBuffer != null) {
                cutoutBuffer.close();
            }
        }
    }
}
