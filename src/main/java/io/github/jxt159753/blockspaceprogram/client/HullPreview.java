package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

final class HullPreview {
    static final int SEPARATION_COLOR = 0xFF52E1F2;
    static final int BYPASS_COLOR = 0xFFFFAD55;
    private static final Direction[] SIDES = Direction.values();
    private static final int[] FAIRING_COLORS = {0xFFFF71A8, 0xFF85EC74};

    private final PartBlockView blocks;
    private final List<List<AABB>> nodeBounds = new ArrayList<>();
    private final List<Edge> outlines;
    private final List<AABB> separations = new ArrayList<>();
    private final Set<AABB> bypasses = new LinkedHashSet<>();
    private final List<HullFairings.Group> fairings;
    private final int[] lobeSides;
    private final boolean fairingError;

    HullPreview(ShipDesign design, boolean diagnoseFairings) {
        var states = new ArrayList<StructureBlock>();
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var owners = new HashMap<BlockPos, Integer>();
        lobeSides = new int[design.nodes().size()];
        Arrays.fill(lobeSides, -1);
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.hull() == null) {
                nodeBounds.add(List.of(node.bounds()));
                continue;
            }
            int owner = i;
            var bounds = new ArrayList<AABB>();
            var origin = BlockPos.containing(node.pose().position());
            node.hull().forEachBlock((pos, state) -> {
                BlockPos cell = origin.offset(pos);
                owners.put(cell, owner);
                structure.put(cell, state);
                states.add(new StructureBlock(cell, state));
                bounds.add(new AABB(cell));
            });
            nodeBounds.add(bounds);
        }
        var bounds = design.bounds();
        int minY = Mth.floor(bounds.minY);
        this.blocks = new PartBlockView(states, minY, Mth.ceil(bounds.maxY) - minY);
        this.outlines = outlineEdges(owners);
        var staged = new ArrayList<ShipDesign.CutFace>();
        for (var link : design.links()) {
            if (!link.separable()) {
                continue;
            }
            if (!link.cutFaces().isEmpty()) {
                var origin = BlockPos.containing(design.nodes().get(link.first().node()).pose().position());
                for (var face : link.cutFaces()) {
                    var block = origin.offset(face.block());
                    staged.add(new ShipDesign.CutFace(block, face.normal()));
                    separations.add(AssemblyViewport.surfaceFace(new AABB(block), face.normal()));
                }
            } else if (!addConnectorFace(design, link.first())) {
                addConnectorFace(design, link.second());
            }
        }
        for (var face : HullAssembly.bypassedFaces(structure, owners, staged)) {
            bypasses.add(AssemblyViewport.surfaceFace(new AABB(face.block()), face.normal()));
        }
        fairings = HullFairings.groups(design);
        fairingError = diagnoseFairings && fairings.stream().anyMatch(group -> !group.valid());
        for (var fairing : fairings) {
            if (fairing.valid()) {
                fairing.assignLobes(design, lobeSides);
            } else if (fairingError) {
                for (var face : fairing.warnings()) {
                    bypasses.add(AssemblyViewport.surfaceFace(new AABB(face.block()), face.normal()));
                }
            }
        }
        if (fairingError) {
            separations.removeIf(bypasses::contains);
        }
    }

    private boolean addConnectorFace(ShipDesign design, ShipDesign.Endpoint end) {
        var node = design.nodes().get(end.node());
        if (node.part() == null || end.marker() < 0) {
            return false;
        }
        var marker = node.part().connectors().get(end.marker());
        if (marker.kind() != PartConnector.Kind.SEPARATION) {
            return false;
        }
        separations.add(node.transform(marker.modelFace()));
        return true;
    }

    private static List<Edge> outlineEdges(Map<BlockPos, Integer> owners) {
        var faces = new HashMap<Edge, Integer>();
        owners.forEach((pos, node) -> {
            for (var normal : SIDES) {
                if (node.equals(owners.get(pos.relative(normal)))) {
                    continue;
                }
                var corner = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? pos.relative(normal) : pos;
                for (var side : SIDES) {
                    if (side.getAxis() == normal.getAxis()) {
                        continue;
                    }
                    var start = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? corner.relative(side) : corner;
                    var normalAxis = normal.getAxis();
                    var sideAxis = side.getAxis();
                    var along = normalAxis != Direction.Axis.X && sideAxis != Direction.Axis.X ? Direction.EAST
                            : normalAxis != Direction.Axis.Y && sideAxis != Direction.Axis.Y ? Direction.UP : Direction.SOUTH;
                    // Coplanar faces in the same node cancel their shared edge.
                    faces.merge(new Edge(start, along, node), 1 << normal.ordinal(), (first, second) -> first ^ second);
                }
            }
        });
        return faces.entrySet().stream().filter(entry -> entry.getValue() != 0).map(Map.Entry::getKey).toList();
    }

    int color(int node) {
        if (lobeSides[node] >= 0) {
            return FAIRING_COLORS[lobeSides[node]];
        }
        return 0xFF000000 | Mth.hsvToRgb((0.58F + node * 0.618034F) % 1, 0.60F, 1.0F);
    }

    List<HullFairings.Group> fairings() {
        return fairings;
    }

    boolean hasFairingError() {
        return fairingError;
    }

    List<AABB> bounds(int node) {
        return nodeBounds.get(node);
    }

    int separationCount() {
        return separations.size();
    }

    int bypassCount() {
        return bypasses.size();
    }

    void renderBlocks(PoseStack pose, MultiBufferSource buffers) {
        PartMeshRenderer.renderBlocks(blocks, pose, buffers, LightTexture.FULL_BRIGHT);
    }

    void renderOutlines(PoseStack pose, VertexConsumer lines) {
        for (var edge : outlines) {
            var start = edge.start();
            var along = edge.along();
            int color = color(edge.node());
            lines.addVertex(pose.last(), start.getX(), start.getY(), start.getZ()).setColor(color)
                    .setNormal(pose.last(), along.getStepX(), along.getStepY(), along.getStepZ());
            lines.addVertex(pose.last(), start.getX() + along.getStepX(), start.getY() + along.getStepY(),
                    start.getZ() + along.getStepZ()).setColor(color)
                    .setNormal(pose.last(), along.getStepX(), along.getStepY(), along.getStepZ());
        }
    }

    void renderCuts(PoseStack pose, VertexConsumer lines) {
        separations.forEach(box -> AssemblyViewport.renderBox(pose, lines, box.inflate(0.004), SEPARATION_COLOR));
        bypasses.forEach(box -> AssemblyViewport.renderBox(pose, lines, box.inflate(0.004), BYPASS_COLOR));
    }

    private record Edge(BlockPos start, Direction along, int node) {}
}
