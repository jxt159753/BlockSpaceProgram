package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor;
import io.github.jxt159753.blockspaceprogram.assembly.BlueprintInsertion;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipSolarPanel;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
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
import org.joml.Intersectiond;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class AssemblyViewport {
    private static final float SCENE_Z = 120.0F;
    private static final float SCENE_DEPTH = 96.0F;
    static final int OVERLAY_Z = 256;
    private static final RenderType PREVIEW_LINES = overlayLines("bsp_assembly_preview_lines", 1);
    private static final RenderType SEPARATION_LINES = overlayLines("bsp_assembly_separation_lines", 2);
    private static final RenderType FOCUSED_SEPARATION_LINES = overlayLines("bsp_assembly_focused_separation_lines", 2.5F);
    // The viewport shader reads RGB in the low 24 bits and dims nodes with this flag.
    private static final int DIMMED_STYLE = 0x1000000;

    private static final RenderType PREVIEW_FILL = RenderType.create("bsp_assembly_block_preview_fill",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));

    @Nullable private io.github.jxt159753.blockspaceprogram.assembly.JointPreview jointPreview;

    void preview(io.github.jxt159753.blockspaceprogram.assembly.JointPreview preview) {
        jointPreview = preview;
    }

    static void transform(PoseStack pose, io.github.jxt159753.blockspaceprogram.assembly.JointFrames.Frame frame) {
        pose.translate(frame.origin().x(), frame.origin().y(), frame.origin().z());
        pose.mulPose(new Quaternionf(frame.rotation()));
    }

    private static View view = View.APPEARANCE;

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private float yaw = -0.65F;
    private float pitch = 0.32F;
    private float zoomFactor = 1;
    @Nullable
    private HullPreview hull;
    private List<AssemblySeparations.Outline> separations = List.of();
    private List<AssemblyDiagnostic> diagnostics = List.of();
    private List<AssemblyDiagnosticMarkers> diagnosticMarkers = List.of();
    @Nullable private AABB diagnosticBounds;
    private int selectedDiagnostic;
    private boolean locating;
    private int[] segmentColors = {};
    private final BitSet recovered = new BitSet();
    private final Map<Integer, List<ShellFace>> shellFaces = new HashMap<>();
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

    void showDesign(ShipDesign design, @Nullable Integer stackPlane) {
        var fairings = HullFairings.groups(design);
        hull = design.hasHull() ? new HullPreview(design, fairings, hull) : null;
        separations = AssemblySeparations.outlines(design, fairings);
        segmentColors = AssemblyColors.segmentColors(design);
        recovered.clear();
        if (stackPlane != null) {
            for (int i = 0; i < design.nodes().size(); i++) {
                if (design.nodes().get(i).bounds().minY < stackPlane) recovered.set(i);
            }
        }
        shellFaces.clear();
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (node.shell() != null) {
                shellFaces.put(index, node.shell().mesh().stream().map(quad -> new ShellFace(
                        point(node, quad.a().position()), point(node, quad.b().position()),
                        point(node, quad.c().position()), point(node, quad.d().position()))).toList());
            }
        }
    }

    void showDiagnostics(List<AssemblyDiagnostic> entries, int selected) {
        if (!diagnostics.equals(entries)) {
            diagnostics = entries;
            diagnosticMarkers = entries.stream().map(AssemblyDiagnosticMarkers::new).toList();
            diagnosticBounds = diagnosticMarkers.stream().map(AssemblyDiagnosticMarkers::bounds)
                    .filter(java.util.Objects::nonNull).reduce(AABB::minmax).orElse(null);
        }
        if (locating && selectedDiagnostic != selected) {
            zoomFactor = 1;
        }
        selectedDiagnostic = selected;
        if (locating && !canLocate()) {
            resetView();
        }
    }

    boolean canLocate() {
        return !diagnosticMarkers.isEmpty() && diagnosticMarkers.get(selectedDiagnostic).bounds() != null;
    }

    boolean locating() {
        return locating;
    }

    void toggleLocation() {
        locating = canLocate() && !locating;
        zoomFactor = 1;
    }

    void resetView() {
        locating = false;
        zoomFactor = 1;
    }

    private static Vec3 point(ShipDesign.Node node, Point point) {
        return node.point(new Vec3(point.x(), point.y(), point.z()));
    }

    static View view() {
        return view;
    }

    static void setView(View chosen) {
        view = chosen;
    }

    int segmentColor(int node) {
        return segmentColors[node];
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
        AABB bounds;
        if (locating) {
            bounds = diagnosticMarkers.get(selectedDiagnostic).bounds();
        } else {
            bounds = diagnosticBounds == null ? design.bounds() : design.bounds().minmax(diagnosticBounds);
            for (var panel : solar(design).mounts()) {
                bounds = bounds.minmax(panel.extendedBounds());
            }
        }
        Quaternionf view = new Quaternionf().rotationX(pitch).rotateY(yaw);
        var matrix = new Matrix3f().rotation(view);
        double projectedWidth = Math.abs(matrix.m00()) * bounds.getXsize() + Math.abs(matrix.m10()) * bounds.getYsize()
                + Math.abs(matrix.m20()) * bounds.getZsize();
        double projectedHeight = Math.abs(matrix.m01()) * bounds.getXsize() + Math.abs(matrix.m11()) * bounds.getYsize()
                + Math.abs(matrix.m21()) * bounds.getZsize();
        int margin = locating ? 28 : 16;
        float fit = (float) Math.min(Math.max(1, width - margin) / Math.max(1, projectedWidth),
                Math.max(1, height - margin) / Math.max(1, projectedHeight));
        return new Frame(bounds, view, (locating ? fit : Math.min(45, fit)) * zoomFactor);
    }

    Vec3 mousePoint(Frame frame, double mouseX, double mouseY) {
        float rayX = (float) ((mouseX - (x + width / 2.0)) / frame.zoom());
        float rayY = (float) (((y + height / 2.0) - mouseY) / frame.zoom());
        var inverse = new Quaternionf(frame.view()).conjugate();
        return frame.center().add(new Vec3(inverse.transform(new Vector3f(rayX, rayY, 0))));
    }

    @Nullable
    Hit pick(Frame frame, ShipDesign design, double mouseX, double mouseY) {
        return pick(frame, design, mouseX, mouseY, false);
    }

    @Nullable
    Hit pick(Frame frame, ShipDesign design, double mouseX, double mouseY, boolean includeShells) {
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
            var node = design.nodes().get(branch.node());
            if (node.shell() != null) {
                if (includeShells && node.bounds().clip(start, end).isPresent()) {
                    for (var face : shellFaces.getOrDefault(branch.node(), List.of())) {
                        var offset = face.intersect(start, end);
                        if (offset >= 0 && offset <= 1) {
                            Vec3 point = start.lerp(end, offset);
                            double length = start.distanceToSqr(point);
                            if (length < distance) {
                                distance = length;
                                closest = new Hit(branch.node(), face.normal(), point, face);
                            }
                        }
                    }
                }
                continue;
            }
            var boxes = hull == null ? List.of(node.bounds()) : hull.bounds(branch.node());
            var hit = AABB.clip(boxes, start, end, BlockPos.ZERO);
            if (hit != null && start.distanceToSqr(hit.getLocation()) < distance) {
                distance = start.distanceToSqr(hit.getLocation());
                closest = new Hit(branch.node(), hit.getDirection(), hit.getLocation(), null);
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

    Map<Marker, Integer> render(GuiGraphics graphics, Frame frame, ShipDesign design, List<ShipDesign.Node> incoming,
            boolean valid, @Nullable Hit hover, int targetMarker,
            @Nullable AssemblyHullEditor.Plan blockPreview, @Nullable Insertion insertion, @Nullable Focus focus,
            @Nullable BlockPos interstageFallback, @Nullable AssemblyDiagnostic placementObstruction) {
        graphics.fill(x, y, x + width, y + height, 0xFF131D2B);
        graphics.renderOutline(x, y, width, height, 0xFF3B4A60);
        graphics.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
        var pose = graphics.pose();
        Vec3 center = frame.center();
        AABB bounds = frame.bounds().minmax(design.bounds());
        if (diagnosticBounds != null) {
            bounds = bounds.minmax(diagnosticBounds);
        }
        var placementMarkers = placementObstruction == null ? null : new AssemblyDiagnosticMarkers(placementObstruction);
        if (placementMarkers != null && placementMarkers.bounds() != null) {
            bounds = bounds.minmax(placementMarkers.bounds());
        }
        for (var panel : solar(design).mounts()) {
            bounds = bounds.minmax(panel.extendedBounds());
        }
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
        boolean articulated = hull != null && !hull.jointArrows().isEmpty();
        boolean stacking = !recovered.isEmpty() && view == View.APPEARANCE;
        if (view == View.SEGMENTS || focus != null || articulated || stacking) {
            IntUnaryOperator style = node -> {
                int color = stacking ? (recovered.get(node) ? AssemblyColors.RECOVERED : AssemblyColors.BLUEPRINT) & 0xFFFFFF
                        : view == View.SEGMENTS ? segmentColor(node) & 0xFFFFFF
                        : articulated && hull.moving(node) ? AssemblyColors.JOINT & 0xFFFFFF : 0;
                return focus != null && !focus.nodes().get(node) ? color | DIMMED_STYLE : color;
            };
            renderModels(pose, buffers, design, tree, style, PartMeshRenderer.ViewportPass.CUTOUT);
            renderModels(pose, buffers, design, tree, style, PartMeshRenderer.ViewportPass.TRANSLUCENT);
        } else {
            renderModels(pose, buffers, design, tree, node -> 0, PartMeshRenderer.ViewportPass.NORMAL);
        }
        var legend = new EnumMap<Marker, Integer>(Marker.class);
        if (jointPreview != null) {
            var outline = buffers.getBuffer(PREVIEW_LINES);
            for (var cell : jointPreview.collisions()) renderBox(pose, outline, new AABB(cell).inflate(0.01), 0xFFFF3939);
            buffers.endBatch();
            Lighting.setupFor3DItems();
            pose.popPose();
            graphics.disableScissor();
            return legend;
        }
        if (stacking) {
            count(legend, Marker.RECOVERED, recovered.cardinality());
            count(legend, Marker.BLUEPRINT, tree.size() - recovered.cardinality());
        }
        if (view == View.SEGMENTS) {
            count(legend, Marker.SEGMENTS, tree.size());
        }
        var lines = buffers.getBuffer(RenderType.lines());
        for (var branch : tree) {
            var node = design.nodes().get(branch.node());
            if (node.part() == null) {
                continue;
            }
            for (int marker = 0; marker < node.part().connectors().size(); marker++) {
                PartConnector connector = node.part().connectors().get(marker);
                boolean selected = hover != null && hover.node() == branch.node() && marker == targetMarker;
                if (!selected && connector.kind().isStack() && !design.isMarkerUsed(branch.node(), marker)) {
                    renderConnector(pose, lines, node, connector, AssemblyColors.NEUTRAL, false);
                    count(legend, Marker.FREE_PORT, 1);
                }
            }
        }
        buffers.endBatch();
        int previewColor = valid ? AssemblyColors.PLACEMENT : AssemblyColors.ERROR;
        for (ShipDesign.Node node : incoming) {
            pose.pushPose();
            applyPose(node.pose(), pose);
            PartMeshRenderer.renderPreview(node.part(), pose, buffers, FastColor.ARGB32.color(144, previewColor));
            pose.popPose();
        }
        boolean canPlaceBlocks = blockPreview == null || blockPreview.error() == null;
        int blockColor = canPlaceBlocks ? AssemblyColors.PLACEMENT : AssemblyColors.ERROR;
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
        renderDiagnosticFills(pose, buffers, frame, interstageFallback, placementMarkers);
        count(legend, valid ? Marker.CAN_PLACE : Marker.CANNOT_PLACE,
                incoming.size() + (insertion == null ? 0 : insertion.preview().copies().size()));
        renderSeparations(pose, buffers, focus == null ? -1 : focus.separation());
        count(legend, Marker.SEPARATION, separations.size());
        var overlay = buffers.getBuffer(PREVIEW_LINES);
        if (blockPreview != null) {
            blockPreview.blocks().keySet().forEach(pos -> renderBox(pose, overlay, new AABB(pos).inflate(0.009), blockColor));
            count(legend, canPlaceBlocks ? Marker.CAN_PLACE : Marker.CANNOT_PLACE, blockPreview.blocks().size());
        }
        if (hull != null) {
            hull.renderArrows(pose, overlay, focus == null ? null : focus.nodes());
            count(legend, Marker.FAIRING_ARROW, hull.arrowCount());
        }
        var panels = solar(design);
        for (var panel : panels.mounts()) {
            boolean overlaps = panels.conflicts().get(panel.index());
            int color = overlaps ? AssemblyColors.WARNING : FastColor.ARGB32.color(160, AssemblyColors.NEUTRAL);
            renderBox(pose, overlay, panel.extendedBounds().inflate(0.008), color);
            count(legend, overlaps ? Marker.WING_OVERLAP : Marker.WING_RANGE, 1);
        }
        for (ShipDesign.Node node : incoming) {
            renderBox(pose, overlay, node.bounds().inflate(0.008), previewColor);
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
            boolean placing = !incoming.isEmpty() || blockPreview != null && !blockPreview.blocks().isEmpty()
                    || insertion != null && !insertion.preview().copies().isEmpty();
            if (targetMarker >= 0) {
                renderConnector(pose, overlay, node, node.part().connectors().get(targetMarker), AssemblyColors.TARGET, placing);
            } else if (hover.shellFace() != null) {
                hover.shellFace().render(pose, overlay);
            } else {
                AABB boundsOnHit = node.hull() == null ? node.bounds() : new AABB(hover.block());
                AABB face = surfaceFace(boundsOnHit, hover.normal());
                renderFace(pose, overlay, placing ? insetFace(face) : face, hover.normal(), AssemblyColors.TARGET);
            }
            count(legend, Marker.TARGET, 1);
        }
        renderDiagnosticOutlines(pose, overlay, interstageFallback);
        if (placementMarkers != null) {
            placementMarkers.outline(pose, overlay, true);
            count(legend, Marker.ERROR, 1);
        }
        int errors = (int) diagnostics.stream().filter(AssemblyDiagnostic::isError).count();
        count(legend, Marker.ERROR, errors);
        count(legend, Marker.WARNING, diagnostics.size() - errors);
        buffers.endBatch();
        Lighting.setupFor3DItems();
        pose.popPose();
        if (articulated) {
            drawJointNumbers(graphics, frame);
            count(legend, Marker.JOINT, hull.jointArrows().size());
        }
        drawDiagnosticLabels(graphics, frame);
        graphics.disableScissor();
        return legend;
    }

    private void renderDiagnosticFills(PoseStack pose, MultiBufferSource.BufferSource buffers, Frame frame,
            @Nullable BlockPos interstageFallback, @Nullable AssemblyDiagnosticMarkers placementMarkers) {
        if (diagnosticMarkers.isEmpty() && interstageFallback == null && placementMarkers == null) {
            return;
        }
        var towardViewer = new Vec3(new Quaternionf(frame.view()).conjugate().transform(new Vector3f(0, 0, 1)));
        if (!diagnosticMarkers.isEmpty()) {
            var ghosts = buffers.getBuffer(PREVIEW_FILL);
            for (int index = 0; index < diagnosticMarkers.size(); index++) {
                if (index != selectedDiagnostic) {
                    diagnosticMarkers.get(index).renderGhost(pose, ghosts, towardViewer, false);
                }
            }
            diagnosticMarkers.get(selectedDiagnostic).renderGhost(pose, ghosts, towardViewer, true);
            buffers.endBatch(PREVIEW_FILL);
        }
        var fills = buffers.getBuffer(PREVIEW_FILL);
        if (interstageFallback != null) {
            AssemblyDiagnosticMarkers.fillCell(pose, fills, towardViewer, new AABB(interstageFallback).inflate(AssemblyDiagnosticMarkers.OUTSET),
                    FastColor.ARGB32.color(115, AssemblyColors.WARNING));
        }
        for (int index = 0; index < diagnosticMarkers.size(); index++) {
            if (index != selectedDiagnostic) {
                diagnosticMarkers.get(index).fill(pose, fills, towardViewer, false);
            }
        }
        if (!diagnosticMarkers.isEmpty()) {
            diagnosticMarkers.get(selectedDiagnostic).fill(pose, fills, towardViewer, true);
        }
        if (placementMarkers != null) {
            placementMarkers.fill(pose, fills, towardViewer, true);
        }
        buffers.endBatch(PREVIEW_FILL);
    }

    private void renderDiagnosticOutlines(PoseStack pose, VertexConsumer lines, @Nullable BlockPos interstageFallback) {
        if (interstageFallback != null) {
            renderBox(pose, lines, new AABB(interstageFallback).inflate(AssemblyDiagnosticMarkers.OUTSET), AssemblyColors.WARNING);
        }
        for (int index = 0; index < diagnosticMarkers.size(); index++) {
            if (index != selectedDiagnostic) {
                diagnosticMarkers.get(index).outline(pose, lines, false);
            }
        }
        if (!diagnosticMarkers.isEmpty()) {
            diagnosticMarkers.get(selectedDiagnostic).outline(pose, lines, true);
        }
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
            graphics.drawString(font, "#" + arrow.number(), left, top, AssemblyColors.JOINT);
        }
        pose.popPose();
    }

    private void drawDiagnosticLabels(GuiGraphics graphics, Frame frame) {
        for (int index = 0; index < diagnosticMarkers.size(); index++) {
            var markers = diagnosticMarkers.get(index);
            var label = markers.liftLabel();
            if (label == null) {
                continue;
            }
            var tip = markers.tip().subtract(frame.center());
            var offset = frame.view().transform(new Vector3f((float) tip.x, (float) tip.y, (float) tip.z));
            int labelX = (int) Math.round(x + width / 2.0 + offset.x * frame.zoom()) + 4;
            int labelY = (int) Math.round(y + height / 2.0 - offset.y * frame.zoom()) - 4;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, OVERLAY_Z);
            graphics.drawString(Minecraft.getInstance().font, label, labelX, labelY,
                    AssemblyDiagnosticMarkers.tint(255, AssemblyColors.NEUTRAL, index == selectedDiagnostic));
            graphics.pose().popPose();
        }
    }

    private void renderModels(PoseStack pose, MultiBufferSource.BufferSource buffers, ShipDesign design,
            List<ShipDesign.Branch> tree, IntUnaryOperator style, PartMeshRenderer.ViewportPass pass) {
        if (hull != null) {
            hull.renderBlocks(pose, buffers, style, pass, jointPreview);
        }
        for (var branch : tree) {
            var node = design.nodes().get(branch.node());
            if (node.part() != null || node.shell() != null) {
                pose.pushPose();
                if (jointPreview != null && jointPreview.moves(branch.node())) transform(pose, jointPreview.frame());
                applyPose(node.pose(), pose);
                PartMeshRenderer.renderViewportPart(node, pose, buffers, style.applyAsInt(branch.node()), pass);
                pose.popPose();
            }
        }
        buffers.endBatch();
    }

    private void renderSeparations(PoseStack pose, MultiBufferSource.BufferSource buffers, int selected) {
        var lines = buffers.getBuffer(SEPARATION_LINES);
        AssemblySeparations.Outline focused = null;
        for (var outline : separations) {
            if (outline.link() == selected) {
                focused = outline;
            } else {
                int alpha = selected < 0 ? 255 : 150;
                renderEdges(pose, lines, outline.edges(), FastColor.ARGB32.color(alpha, AssemblyColors.SEPARATION));
            }
        }
        buffers.endBatch();
        if (focused != null) {
            renderEdges(pose, buffers.getBuffer(FOCUSED_SEPARATION_LINES), focused.edges(), AssemblyColors.SEPARATION);
            buffers.endBatch();
        }
    }

    private static void count(Map<Marker, Integer> legend, Marker marker, int amount) {
        if (amount > 0) {
            legend.merge(marker, amount, Integer::sum);
        }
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

    private static void renderConnector(PoseStack pose, VertexConsumer lines, ShipDesign.Node node, PartConnector connector,
            int color, boolean inset) {
        Direction normal = node.pose().rotation().rotate(connector.normal());
        AABB face = node.transform(connector.modelFace())
                .move(Vec3.atLowerCornerOf(normal.getNormal()).scale(0.012));
        renderFace(pose, lines, inset ? insetFace(face) : face, normal, color);
    }

    private static AABB insetFace(AABB face) {
        // Leave room for the placement outline when looking straight at the contact.
        Vec3 center = face.getCenter();
        return new AABB(center.lerp(new Vec3(face.minX, face.minY, face.minZ), 0.75),
                center.lerp(new Vec3(face.maxX, face.maxY, face.maxZ), 0.75));
    }

    static void renderFace(PoseStack pose, VertexConsumer lines, AABB face, Direction normal, int color) {
        renderEdges(pose, lines, AssemblySeparations.rectangle(face, normal), color);
    }

    private static void renderEdges(PoseStack pose, VertexConsumer lines, List<AssemblySeparations.Edge> edges, int color) {
        for (var edge : edges) {
            renderLine(pose, lines, edge.start(), edge.end(), color);
        }
    }

    static void renderLine(PoseStack pose, VertexConsumer lines, Vec3 start, Vec3 end, int color) {
        var normal = end.subtract(start).normalize();
        lines.addVertex(pose.last(), (float) start.x, (float) start.y, (float) start.z).setColor(color)
                .setNormal(pose.last(), (float) normal.x, (float) normal.y, (float) normal.z);
        lines.addVertex(pose.last(), (float) end.x, (float) end.y, (float) end.z).setColor(color)
                .setNormal(pose.last(), (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static RenderType overlayLines(String name, float scale) {
        var width = new RenderStateShard.LineStateShard(OptionalDouble.empty()) {
            @Override
            public void setupRenderState() {
                super.setupRenderState();
                RenderSystem.lineWidth(RenderSystem.getShaderLineWidth() * scale);
            }
        };
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                        .setLineState(width)
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .createCompositeState(false));
    }

    static void renderBox(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, lines, box, FastColor.ARGB32.red(color) / 255.0F,
                FastColor.ARGB32.green(color) / 255.0F, FastColor.ARGB32.blue(color) / 255.0F,
                FastColor.ARGB32.alpha(color) / 255.0F);
    }

    static void renderPart(ShipDesign.Node node, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        applyPose(node.pose(), pose);
        if (node.shell() != null) {
            PartMeshRenderer.renderShell(node.shell(), pose, buffers, light);
        } else {
            PartMeshRenderer.render(node.part(), pose, buffers, light);
        }
        pose.popPose();
    }

    private static void applyPose(PartPose part, PoseStack pose) {
        Vec3 origin = part.position();
        pose.translate(origin.x, origin.y, origin.z);
        pose.mulPose(PartPose.orientation(part.rotation()));
    }

    record Insertion(ShipDesign design, BlueprintInsertion.Preview preview) {}

    enum View { APPEARANCE, SEGMENTS }

    enum Marker {
        RECOVERED("legend_recovered", AssemblyColors.RECOVERED),
        BLUEPRINT("legend_blueprint", AssemblyColors.BLUEPRINT),
        SEPARATION("hull_separation_faces", AssemblyColors.SEPARATION),
        WING_OVERLAP("legend_wing_overlap", AssemblyColors.WARNING),
        ERROR("legend_errors", AssemblyColors.ERROR),
        WARNING("legend_warnings", AssemblyColors.WARNING),
        TARGET("legend_target", AssemblyColors.TARGET),
        CAN_PLACE("legend_can_place", AssemblyColors.PLACEMENT),
        CANNOT_PLACE("legend_cannot_place", AssemblyColors.ERROR),
        FREE_PORT("legend_free_port", AssemblyColors.NEUTRAL),
        FAIRING_ARROW("legend_fairing_arrow", AssemblyColors.NEUTRAL),
        WING_RANGE("legend_wing_range", AssemblyColors.NEUTRAL),
        JOINT("joint_segments", AssemblyColors.JOINT),
        SEGMENTS("legend_segments", 0);

        final String label;
        final int color;

        Marker(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    record Focus(BitSet nodes, int separation) {}

    record Frame(AABB bounds, Quaternionf view, float zoom) {
        Vec3 center() {
            return bounds.getCenter();
        }
    }
    record Hit(int node, Direction normal, Vec3 position, @Nullable ShellFace shellFace) {
        BlockPos block() {
            return BlockPos.containing(position.relative(normal, -0.5));
        }
    }

    private record ShellFace(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        double intersect(Vec3 start, Vec3 end) {
            var ray = end.subtract(start);
            double first = triangle(start, ray, a, b, c);
            return first >= 0 ? first : triangle(start, ray, a, c, d);
        }

        private static double triangle(Vec3 start, Vec3 ray, Vec3 a, Vec3 b, Vec3 c) {
            return Intersectiond.intersectRayTriangle(start.x, start.y, start.z, ray.x, ray.y, ray.z,
                    a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, 1.0E-8);
        }

        Direction normal() {
            var normal = b.subtract(a).cross(d.subtract(a));
            return Direction.getNearest(normal.x, normal.y, normal.z);
        }

        void render(PoseStack pose, VertexConsumer lines) {
            renderLine(pose, lines, a, b, AssemblyColors.TARGET);
            renderLine(pose, lines, b, c, AssemblyColors.TARGET);
            renderLine(pose, lines, c, d, AssemblyColors.TARGET);
            renderLine(pose, lines, d, a, AssemblyColors.TARGET);
        }
    }
}
