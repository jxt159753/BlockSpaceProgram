package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.SmoothTankHulls;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipJoints;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class HullPreview {
    private static final int SECTION_SIZE = 8;
    private static final int MODEL_NEIGHBOR_RANGE = 2;
    private final List<Section> sections;
    private final SmoothTankHulls.Layout tanks;
    private final List<List<AABB>> nodeBounds = new ArrayList<>();
    private final List<Arrow> arrows = new ArrayList<>();

    private final List<AxisArrow> jointArrows;
    private final BitSet moving = new BitSet();
    private final int segmentCount;

    List<AxisArrow> jointArrows() {
        return jointArrows;
    }

    int segmentCount() {
        return segmentCount;
    }

    boolean moving(int node) {
        return moving.get(node);
    }

    HullPreview(ShipDesign design, List<HullFairings.Group> fairings, @Nullable HullPreview previous) {
        var joints = ShipJoints.connections(design);
        jointArrows = joints.stream().map(connection -> new AxisArrow(connection.number(), connection.joint().origin(),
                connection.joint().axis())).toList();
        if (joints.isEmpty()) {
            segmentCount = 1;
        } else {
            var activeEnds = new BitSet();
            joints.forEach(connection -> activeEnds.set(connection.active()));
            var segments = ShipJoints.segments(design);
            segmentCount = segments.size();
            for (var segment : segments) {
                if (segment.stream().anyMatch(activeEnds::get)) {
                    segment.forEach(moving::set);
                }
            }
        }
        tanks = PartMeshRenderer.smoothTanks(design);
        var states = new ArrayList<HullBlock>();
        var owners = new HashMap<BlockPos, Integer>();
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.hull() == null) {
                nodeBounds.add(node.shell() == null ? List.of(node.bounds()) : List.of());
                continue;
            }
            int owner = i;
            var bounds = new ArrayList<AABB>();
            var origin = BlockPos.containing(node.pose().position());
            node.hull().forEachBlock((pos, state) -> {
                BlockPos cell = origin.offset(pos);
                owners.put(cell, owner);
                if (!tanks.covered().contains(cell)) {
                    states.add(new HullBlock(cell, state));
                }
                bounds.add(new AABB(cell));
            });
            nodeBounds.add(bounds);
        }
        sections = sections(states, owners, previous == null ? List.of() : previous.sections);
        for (var fairing : fairings) {
            var axis = fairing.axis();
            var span = Vec3.atLowerCornerOf(axis.getNormal());
            var box = fairing.nodes().stream().map(index -> design.nodes().get(index).bounds())
                    .reduce(AABB::minmax).orElseThrow();
            double width = Math.max(box.getXsize() * (1 - Math.abs(span.x)),
                    Math.max(box.getYsize() * (1 - Math.abs(span.y)), box.getZsize() * (1 - Math.abs(span.z))));
            double length = Math.max(1, width * 0.38);
            for (var ejection : fairing.ejections(design)) {
                arrows.add(new Arrow(ejection, span, length));
            }
        }
    }

    /** Keep cached meshes for the sections outside the edit and its model-neighbor range. */
    private static List<Section> sections(List<HullBlock> blocks, Map<BlockPos, Integer> owners, List<Section> previous) {
        var cached = new HashMap<SectionKey, Section>();
        previous.forEach(section -> cached.put(section.key(), section));
        var contents = new LinkedHashMap<BlockPos, List<HullBlock>>();
        var neighbors = new HashMap<BlockPos, List<HullBlock>>();
        blocks.sort(java.util.Comparator.comparing(HullBlock::pos));
        for (var block : blocks) {
            var section = sectionAt(block.pos());
            contents.computeIfAbsent(section, key -> new ArrayList<>()).add(block);
        }
        for (var block : blocks) {
            var pos = block.pos();
            var own = sectionAt(pos);
            var min = sectionAt(pos.offset(-MODEL_NEIGHBOR_RANGE, -MODEL_NEIGHBOR_RANGE, -MODEL_NEIGHBOR_RANGE));
            var max = sectionAt(pos.offset(MODEL_NEIGHBOR_RANGE, MODEL_NEIGHBOR_RANGE, MODEL_NEIGHBOR_RANGE));
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    for (int x = min.getX(); x <= max.getX(); x++) {
                        var section = new BlockPos(x, y, z);
                        if (!section.equals(own) && contents.containsKey(section)) {
                            neighbors.computeIfAbsent(section, key -> new ArrayList<>()).add(block);
                        }
                    }
                }
            }
        }
        return contents.entrySet().stream().map(entry -> {
            var key = new SectionKey(List.copyOf(entry.getValue()), List.copyOf(neighbors.getOrDefault(entry.getKey(), List.of())));
            var existing = cached.get(key);
            PartBlockView view;
            if (existing == null) {
                int y = entry.getKey().getY() * SECTION_SIZE - MODEL_NEIGHBOR_RANGE;
                view = new PartBlockView(key.blocks, key.neighbors, y, SECTION_SIZE + 2 * MODEL_NEIGHBOR_RANGE);
            } else {
                view = existing.view();
            }
            // Each node shares the section's view so textures and culling still see adjacent nodes.
            var byNode = new LinkedHashMap<Integer, List<HullBlock>>();
            key.blocks.forEach(block -> byNode.computeIfAbsent(owners.get(block.pos()), node -> new ArrayList<>()).add(block));
            var meshes = byNode.entrySet().stream().map(node ->
                    new NodeSection(node.getKey(), new MeshKey(key, List.copyOf(node.getValue())))).toList();
            return new Section(key, view, meshes);
        }).toList();
    }

    private static BlockPos sectionAt(BlockPos pos) {
        return new BlockPos(Math.floorDiv(pos.getX(), SECTION_SIZE), Math.floorDiv(pos.getY(), SECTION_SIZE),
                Math.floorDiv(pos.getZ(), SECTION_SIZE));
    }

    private record Section(SectionKey key, PartBlockView view, List<NodeSection> meshes) {}

    private record NodeSection(int node, MeshKey mesh) {}

    private record MeshKey(SectionKey section, List<HullBlock> blocks) {}

    private static final class SectionKey {
        private final List<HullBlock> blocks;
        private final List<HullBlock> neighbors;
        private final int hash;

        private SectionKey(List<HullBlock> blocks, List<HullBlock> neighbors) {
            this.blocks = blocks;
            this.neighbors = neighbors;
            this.hash = 31 * blocks.hashCode() + neighbors.hashCode();
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof SectionKey key && hash == key.hash
                    && blocks.equals(key.blocks) && neighbors.equals(key.neighbors);
        }
    }

    List<AABB> bounds(int node) {
        return nodeBounds.get(node);
    }

    void renderBlocks(PoseStack pose, MultiBufferSource buffers, IntUnaryOperator style, PartMeshRenderer.ViewportPass pass,
            @Nullable io.github.jxt159753.blockspaceprogram.assembly.JointPreview preview) {
        for (var section : sections) {
            for (var mesh : section.meshes()) {
                boolean movingMesh = preview != null && preview.moves(mesh.node());
                if (movingMesh) {
                    pose.pushPose();
                    AssemblyViewport.transform(pose, preview.frame());
                }
                PartMeshRenderer.renderViewportBlocks(section.view(), mesh.mesh().blocks(), mesh.mesh(), pose, buffers,
                        style.applyAsInt(mesh.node()), pass);
                if (movingMesh) pose.popPose();
            }
        }
        if (preview == null) {
            PartMeshRenderer.renderViewportSmoothTanks(tanks, pose, buffers, style, pass);
        } else {
            for (var shell : tanks.shells()) {
                pose.pushPose();
                if (preview.moves(shell.node())) AssemblyViewport.transform(pose, preview.frame());
                var one = new SmoothTankHulls.Layout(List.of(shell), java.util.Set.of());
                PartMeshRenderer.renderViewportSmoothTanks(one, pose, buffers, style, pass);
                pose.popPose();
            }
        }
    }

    int arrowCount() {
        return arrows.size();
    }

    void renderArrows(PoseStack pose, VertexConsumer lines, @Nullable BitSet focusedNodes) {
        for (var arrow : arrows) {
            var ejection = arrow.ejection();
            var direction = ejection.direction();
            var span = arrow.span();
            if (Math.abs(direction.dot(span)) > 0.99) {
                span = Vec3.atLowerCornerOf((span.x == 0 ? Direction.EAST : Direction.UP).getNormal());
            }
            int color = focusedNodes != null && !focusedNodes.get(ejection.node())
                    ? FastColor.ARGB32.color(102, AssemblyColors.NEUTRAL) : AssemblyColors.NEUTRAL;
            renderArrow(pose, lines, ejection.center(), direction, span, arrow.length(), color);
        }
        for (var joint : jointArrows) {
            var wing = joint.axis().getAxis() == Direction.Axis.Y ? Direction.EAST : Direction.UP;
            renderArrow(pose, lines, joint.origin(), Vec3.atLowerCornerOf(joint.axis().getNormal()),
                    Vec3.atLowerCornerOf(wing.getNormal()), AxisArrow.LENGTH, AssemblyColors.JOINT);
        }
    }

    private static void renderArrow(PoseStack pose, VertexConsumer lines, Vec3 origin, Vec3 direction, Vec3 span,
            double length, int color) {
        var tip = origin.add(direction.scale(length));
        var head = tip.subtract(direction.scale(length * 0.28));
        var wing = span.scale(length * 0.16);
        AssemblyViewport.renderLine(pose, lines, origin, tip, color);
        AssemblyViewport.renderLine(pose, lines, tip, head.add(wing), color);
        AssemblyViewport.renderLine(pose, lines, tip, head.subtract(wing), color);
    }

    private record Arrow(HullFairings.Ejection ejection, Vec3 span, double length) {}

    record AxisArrow(int number, Vec3 origin, Direction axis) {
        private static final double LENGTH = 0.95;

        Vec3 tip() {
            return origin.relative(axis, LENGTH);
        }
    }
}
