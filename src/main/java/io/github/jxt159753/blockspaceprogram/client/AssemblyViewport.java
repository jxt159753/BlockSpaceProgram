package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintInsertion;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipSolarPanel;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class AssemblyViewport {
    private static final float SCENE_Z = 120.0F;
    private static final float SCENE_DEPTH = 96.0F;
    static final int OVERLAY_Z = 256;
    private static final int PORT_COLOR = 0xFF4DD4FF;
    private static final int TARGET_COLOR = 0xFFFFD15C;
    private static final int VALID_PREVIEW = 0xFF6BFF8F;
    private static final int INVALID_PREVIEW = 0xFFFF6672;
    private static final RenderType PREVIEW_LINES = RenderType.create("bsp_assembly_preview_lines",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                    .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.empty()))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));

    private static final RenderType PREVIEW_FILL = RenderType.create("bsp_assembly_block_preview_fill",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private float yaw = -0.65F;
    private float pitch = 0.32F;
    private float zoomFactor = 1;
    @Nullable
    private HullPreview hull;
    @Nullable private ShipDesign solarLayout;
    private ShipSolarPanel.Preview solar;

    AssemblyViewport(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    void orbit(double dx, double dy) {
        yaw = (yaw + (float) dx * 0.02F) % Mth.TWO_PI;
        pitch = Mth.clamp(pitch + (float) dy * 0.02F, -1.55F, 1.55F);
    }

    void zoom(double amount) {
        zoomFactor = Mth.clamp(zoomFactor * (float) Math.pow(1.2, amount), 0.45F, 6.0F);
    }

    void showHull(ShipDesign design, boolean diagnoseFairings, boolean showFairingArrows, List<BlockPos> noseObstructions,
            List<ShipDesign.CutFace> jointHighlights) {
        hull = design.hasHull() ? new HullPreview(design, diagnoseFairings, showFairingArrows, noseObstructions,
                jointHighlights, hull) : null;
    }

    @Nullable
    HullPreview hull() {
        return hull;
    }

    ShipSolarPanel.Preview solar(ShipDesign design) {
        if (solarLayout != design) {
            solar = ShipSolarPanel.preview(design);
            solarLayout = design;
        }
        return solar;
    }

    Frame frame(ShipDesign design) {
        AABB bounds = design.bounds();
        for (var panel : solar(design).mounts()) {
            bounds = bounds.minmax(panel.extendedBounds());
        }
        Quaternionf view = new Quaternionf().rotationX(pitch).rotateY(yaw);
        var matrix = new Matrix3f().rotation(view);
        double projectedWidth = Math.abs(matrix.m00()) * bounds.getXsize() + Math.abs(matrix.m10()) * bounds.getYsize()
                + Math.abs(matrix.m20()) * bounds.getZsize();
        double projectedHeight = Math.abs(matrix.m01()) * bounds.getXsize() + Math.abs(matrix.m11()) * bounds.getYsize()
                + Math.abs(matrix.m21()) * bounds.getZsize();
        float fit = (float) Math.min((width - 16) / Math.max(1, projectedWidth), (height - 16) / Math.max(1, projectedHeight));
        return new Frame(bounds, view, Math.min(45, fit) * zoomFactor);
    }

    Vec3 mousePoint(Frame frame, double mouseX, double mouseY) {
        float rayX = (float) ((mouseX - (x + width / 2.0)) / frame.zoom());
        float rayY = (float) (((y + height / 2.0) - mouseY) / frame.zoom());
        var inverse = new Quaternionf(frame.view()).conjugate();
        return frame.center().add(new Vec3(inverse.transform(new Vector3f(rayX, rayY, 0))));
    }

    @Nullable
    Hit pick(Frame frame, ShipDesign design, double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return null;
        }
        float rayX = (float) ((mouseX - (x + width / 2.0)) / frame.zoom());
        float rayY = (float) (((y + height / 2.0) - mouseY) / frame.zoom());
        var inverse = new Quaternionf(frame.view()).conjugate();
        Vec3 center = frame.center();
        float reach = Math.max(1024, (float) (frame.bounds().getSize() + 1) * 2);
        // The viewport looks toward -Z in view space.
        Vec3 start = center.add(new Vec3(inverse.transform(new Vector3f(rayX, rayY, reach))));
        Vec3 end = center.add(new Vec3(inverse.transform(new Vector3f(rayX, rayY, -reach))));
        Hit closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (ShipDesign.Branch branch : design.tree(Set.of())) {
            var boxes = hull == null ? List.of(design.nodes().get(branch.node()).bounds()) : hull.bounds(branch.node());
            var hit = AABB.clip(boxes, start, end, BlockPos.ZERO);
            if (hit != null && start.distanceToSqr(hit.getLocation()) < distance) {
                distance = start.distanceToSqr(hit.getLocation());
                closest = new Hit(branch.node(), hit.getDirection(), hit.getLocation());
            }
        }
        return closest;
    }

    int stackMarker(ShipDesign design, Hit hit, Frame frame) {
        ShipDesign.Node node = design.nodes().get(hit.node());
        if (node.part() == null) {
            return -1;
        }
        int index = -1;
        double nearest = 5 / frame.zoom();
        for (int i = 0; i < node.part().connectors().size(); i++) {
            PartConnector connector = node.part().connectors().get(i);
            if (!connector.kind().isStack() || node.pose().rotation().rotate(connector.normal()) != hit.normal()
                    || design.isMarkerUsed(hit.node(), i)) {
                continue;
            }
            AABB face = node.transform(connector.modelFace());
            double distance = Math.sqrt(face.distanceToSqr(hit.position()));
            if (distance < nearest) {
                nearest = distance;
                index = i;
            }
        }
        return index;
    }

    void render(GuiGraphics graphics, Frame frame, ShipDesign design, List<ShipDesign.Node> incoming, boolean valid,
            @Nullable Hit hover, boolean showPorts, int targetMarker, boolean showSurface,
            @Nullable AssemblyHullEditor.Plan blockPreview, @Nullable Insertion insertion) {
        graphics.fill(x, y, x + width, y + height, 0xFF131D2B);
        graphics.renderOutline(x, y, width, height, 0xFF3B4A60);
        graphics.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
        var pose = graphics.pose();
        Vec3 center = frame.center();
        AABB bounds = frame.bounds();
        for (ShipDesign.Node node : incoming) {
            bounds = bounds.minmax(node.bounds());
        }
        if (blockPreview != null) {
            for (var pos : blockPreview.blocks().keySet()) {
                bounds = bounds.minmax(new AABB(pos));
            }
        }
        if (insertion != null) {
            var sourceBounds = insertion.design().bounds();
            for (var copy : insertion.preview().copies()) {
                bounds = bounds.minmax(PartPose.rotateBounds(copy.rotation(), sourceBounds).move(copy.position()));
            }
        }
        double depthRadius = new Vec3(
                Math.max(center.x - bounds.minX, bounds.maxX - center.x),
                Math.max(center.y - bounds.minY, bounds.maxY - center.y),
                Math.max(center.z - bounds.minZ, bounds.maxZ - center.z)).length() + 0.05;
        pose.pushPose();
        pose.translate(x + width / 2.0, y + height / 2.0, SCENE_Z);
        // Larger GUI Z is closer to the viewer, matching view-space Z.
        pose.scale(frame.zoom(), -frame.zoom(), frame.zoom());
        // Preserve the normal orientation used by the inventory lights.
        pose.last().normal().scale(1, 1, -1);
        // Compress position depth to fit between the background and the GUI overlay.
        pose.last().pose().scale(1, 1, (float) Math.min(1, SCENE_DEPTH / (frame.zoom() * depthRadius)));
        pose.mulPose(frame.view());
        pose.translate(-center.x, -center.y, -center.z);

        Lighting.setupForEntityInInventory();
        var buffers = graphics.bufferSource();
        var tree = design.tree(Set.of());
        if (hull != null) {
            hull.renderBlocks(pose, buffers);
        }
        for (ShipDesign.Branch branch : tree) {
            var node = design.nodes().get(branch.node());
            if (node.part() != null || node.shell() != null) {
                renderPart(node, pose, buffers, LightTexture.FULL_BRIGHT, hull == null ? -1 : hull.tint(branch.node()));
            }
        }
        buffers.endBatch();
        var lines = buffers.getBuffer(RenderType.lines());
        if (hull != null) {
            hull.renderOutlines(pose, lines);
        }
        for (ShipDesign.Branch branch : tree) {
            ShipDesign.Node node = design.nodes().get(branch.node());
            if (node.shell() != null) {
                continue;
            }
            if (node.hull() != null) {
                if (hull == null) {
                    LevelRenderer.renderLineBox(pose, lines, node.bounds(), 0.45F, 0.65F, 0.82F, 1);
                }
                continue;
            }
            if (hull != null) {
                renderBox(pose, lines, node.bounds(), hull.color(branch.node()));
            }
            if (showPorts) {
                for (int marker = 0; marker < node.part().connectors().size(); marker++) {
                    PartConnector connector = node.part().connectors().get(marker);
                    boolean selected = hover != null && hover.node() == branch.node() && marker == targetMarker;
                    if (!selected && connector.kind().isStack() && !design.isMarkerUsed(branch.node(), marker)) {
                        renderConnector(pose, lines, node, connector, PORT_COLOR);
                    }
                }
            }
        }
        if ((hull == null || showPorts) && hover != null && targetMarker < 0 && !showSurface
                && design.nodes().get(hover.node()).part() != null) {
            renderBox(pose, lines, design.nodes().get(hover.node()).bounds().inflate(0.008), TARGET_COLOR);
        }
        buffers.endBatch();
        int previewColor = valid ? VALID_PREVIEW : INVALID_PREVIEW;
        for (ShipDesign.Node node : incoming) {
            pose.pushPose();
            applyPose(node.pose(), pose);
            PartMeshRenderer.renderPreview(node.part(), pose, buffers, FastColor.ARGB32.color(144, previewColor));
            pose.popPose();
        }
        int blockColor = blockPreview == null || blockPreview.error() == null ? VALID_PREVIEW : INVALID_PREVIEW;
        if (blockPreview != null) {
            int tint = FastColor.ARGB32.color(144, blockColor);
            blockPreview.blocks().forEach((pos, state) -> {
                pose.pushPose();
                pose.translate(pos.getX() - 0.008, pos.getY() - 0.008, pos.getZ() - 0.008);
                pose.scale(1.016F, 1.016F, 1.016F);
                if (!PartMeshRenderer.renderBlockPreview(state, pose, buffers, tint)) {
                    fillPreviewCell(pose, buffers.getBuffer(PREVIEW_FILL), tint);
                }
                pose.popPose();
            });
        }
        if (insertion != null) {
            renderInsertion(insertion, pose, buffers, FastColor.ARGB32.color(144, previewColor));
        }
        buffers.endBatch();
        var overlay = buffers.getBuffer(PREVIEW_LINES);
        if (blockPreview != null) {
            blockPreview.blocks().keySet().forEach(pos -> renderBox(pose, overlay, new AABB(pos).inflate(0.009), blockColor));
        }
        if (hull != null) {
            hull.renderCuts(pose, overlay);
            hull.renderArrows(pose, overlay);
        }
        var panels = solar(design);
        for (var panel : panels.mounts()) {
            int color = panels.conflicts().get(panel.index()) ? 0xD9FFAD55 : 0xB055CAFF;
            renderBox(pose, overlay, panel.extendedBounds().inflate(0.008), color);
        }
        for (ShipDesign.Node node : incoming) {
            renderBox(pose, overlay, node.bounds().inflate(0.008), previewColor);
            for (PartConnector connector : node.part().connectors()) {
                renderConnector(pose, overlay, node, connector, PORT_COLOR);
            }
        }
        if (insertion != null && !valid) {
            for (var copy : insertion.preview().copies()) {
                pose.pushPose();
                applyPose(copy, pose);
                renderBox(pose, overlay, insertion.design().bounds().inflate(0.008), previewColor);
                pose.popPose();
            }
        }
        if (hover != null) {
            var node = design.nodes().get(hover.node());
            if (targetMarker >= 0) {
                renderConnector(pose, overlay, node, node.part().connectors().get(targetMarker), TARGET_COLOR);
            } else if (showSurface) {
                AABB boundsOnHit = node.hull() == null ? node.bounds() : new AABB(hover.block());
                renderBox(pose, overlay, surfaceFace(boundsOnHit, hover.normal()).inflate(0.002), TARGET_COLOR);
            }
        }
        buffers.endBatch();
        Lighting.setupFor3DItems();
        pose.popPose();
        if (hull != null && !hull.jointArrows().isEmpty()) {
            drawJointNumbers(graphics, frame);
        }
        graphics.disableScissor();
    }

    private void drawJointNumbers(GuiGraphics graphics, Frame frame) {
        var font = Minecraft.getInstance().font;
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(0, 0, OVERLAY_Z);
        for (var arrow : hull.jointArrows()) {
            Vec3 offset = arrow.tip().subtract(frame.center());
            var tip = frame.view().transform(offset.toVector3f());
            int left = Math.round(x + width / 2f + tip.x() * frame.zoom()) + 3;
            int top = Math.round(y + height / 2f - tip.y() * frame.zoom()) - font.lineHeight;
            graphics.drawString(font, "#" + arrow.number(), left, top, HullPreview.JOINT_COLOR);
        }
        pose.popPose();
    }

    private static void renderInsertion(Insertion insertion, PoseStack pose, MultiBufferSource buffers, int tint) {
        var blueprint = insertion.design();
        for (var copy : insertion.preview().copies()) {
            pose.pushPose();
            applyPose(copy, pose);
            PartMeshRenderer.renderHullPreview(blueprint, pose, buffers, tint);
            for (var node : blueprint.nodes()) {
                if (node.part() != null || node.shell() != null) {
                    pose.pushPose();
                    applyPose(node.pose(), pose);
                    if (node.part() != null) {
                        PartMeshRenderer.renderPreview(node.part(), pose, buffers, tint);
                    } else {
                        PartMeshRenderer.renderShellPreview(node.shell(), pose, buffers, tint);
                    }
                    pose.popPose();
                }
            }
            pose.popPose();
        }
    }

    private static void fillPreviewCell(PoseStack pose, VertexConsumer vertices, int tint) {
        for (var direction : Direction.values()) {
            var side = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1f : 0f;
            for (int corner = 0; corner < 4; corner++) {
                float u = corner == 1 || corner == 2 ? 1 : 0;
                float v = corner >= 2 ? 1 : 0;
                switch (direction.getAxis()) {
                    case X -> vertices.addVertex(pose.last(), side, u, v).setColor(tint);
                    case Y -> vertices.addVertex(pose.last(), u, side, v).setColor(tint);
                    case Z -> vertices.addVertex(pose.last(), u, v, side).setColor(tint);
                }
            }
        }
    }

    static AABB surfaceFace(AABB box, Direction normal) {
        Direction.Axis axis = normal.getAxis();
        double edge = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
        return switch (axis) {
            case X -> box.setMinX(edge).setMaxX(edge);
            case Y -> box.setMinY(edge).setMaxY(edge);
            case Z -> box.setMinZ(edge).setMaxZ(edge);
        };
    }

    private static void renderConnector(PoseStack pose, VertexConsumer lines, ShipDesign.Node node, PartConnector connector, int color) {
        Direction normal = node.pose().rotation().rotate(connector.normal());
        AABB face = node.transform(connector.modelFace())
                .move(Vec3.atLowerCornerOf(normal.getNormal()).scale(0.012));
        renderBox(pose, lines, face.inflate(0.002), color);
    }

    static void renderBox(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, lines, box, FastColor.ARGB32.red(color) / 255.0F,
                FastColor.ARGB32.green(color) / 255.0F, FastColor.ARGB32.blue(color) / 255.0F,
                FastColor.ARGB32.alpha(color) / 255.0F);
    }

    static void renderPart(ShipDesign.Node node, PoseStack pose, MultiBufferSource buffers, int light) {
        renderPart(node, pose, buffers, light, -1);
    }

    private static void renderPart(ShipDesign.Node node, PoseStack pose, MultiBufferSource buffers, int light, int tint) {
        pose.pushPose();
        applyPose(node.pose(), pose);
        if (node.shell() != null) {
            PartMeshRenderer.renderShell(node.shell(), pose, buffers, light, tint);
        } else {
            PartMeshRenderer.render(node.part(), pose, buffers, light, tint);
        }
        pose.popPose();
    }

    private static void applyPose(PartPose part, PoseStack pose) {
        Vec3 origin = part.position();
        pose.translate(origin.x, origin.y, origin.z);
        pose.mulPose(PartPose.orientation(part.rotation()));
    }

    record Insertion(ShipDesign design, BlueprintInsertion.Preview preview) {}

    record Frame(AABB bounds, Quaternionf view, float zoom) {
        Vec3 center() {
            return bounds.getCenter();
        }
    }
    record Hit(int node, Direction normal, Vec3 position) {
        BlockPos block() {
            return BlockPos.containing(position.relative(normal, -0.5));
        }
    }
}
