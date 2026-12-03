package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class HullPreview {
    static final int SEPARATION_COLOR = 0xFF52E1F2;
    static final int BYPASS_COLOR = 0xFFFFAD55;
    private static final Direction[] SIDES = Direction.values();
    private static final int[] FAIRING_COLORS = {0xFFFF71A8, 0xFF85EC74};

    private static final int SECTION_SIZE = 8;
    private static final int MODEL_NEIGHBOR_RANGE = 2;
    private final List<Section> sections;
    private final PartMeshRenderer.HullAppearance appearance;
    private final List<ShipDesign.Node> fairingNodes;
    private final List<List<AABB>> nodeBounds = new ArrayList<>();
    private final List<Edge> outlines;
    private final List<AABB> separations = new ArrayList<>();
    private final Set<AABB> bypasses = new LinkedHashSet<>();
    private final List<HullFairings.Group> fairings;
    private final List<Arrow> arrows = new ArrayList<>();
    private final int[] lobeSides;
    private final boolean fairingError;
    private final List<BlockPos> noseObstructions;

    HullPreview(ShipDesign design, boolean diagnoseFairings, List<BlockPos> noseObstructions) {
        this(design, diagnoseFairings, noseObstructions, null);
    }

    HullPreview(ShipDesign design, boolean diagnoseFairings, List<BlockPos> noseObstructions, @Nullable HullPreview previous) {
        this.noseObstructions = noseObstructions;
        appearance = PartMeshRenderer.hullAppearance(design);
        fairingNodes = design.nodes().stream().filter(node -> !node.fairingSlices().isEmpty()).toList();
        var states = new ArrayList<HullBlock>();
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var owners = new HashMap<BlockPos, Integer>();
        lobeSides = new int[design.nodes().size()];
        Arrays.fill(lobeSides, -1);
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
                structure.put(cell, state);
                if (!appearance.covered().contains(cell)) {
                    states.add(new HullBlock(cell, state));
                }
                bounds.add(new AABB(cell));
            });
            nodeBounds.add(bounds);
        }
        sections = sections(states, previous == null ? List.of() : previous.sections);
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
        boolean missingEnvelope = false;
        if (diagnoseFairings) {
            var coveredBases = new HashSet<BlockPos>();
            for (var fairing : fairings) {
                if (fairing.isEnvelope(design)) {
                    coveredBases.add(fairing.id(design));
                }
            }
            for (var block : structure.entrySet()) {
                if (block.getValue().is(BlockSpaceProgram.FAIRING_BASE.get()) && !coveredBases.contains(block.getKey())) {
                    missingEnvelope = true;
                    var normal = block.getValue().getValue(BlockStateProperties.FACING);
                    bypasses.add(AssemblyViewport.surfaceFace(new AABB(block.getKey()), normal));
                }
            }
        }
        fairingError = diagnoseFairings && (missingEnvelope || fairings.stream().anyMatch(group -> !group.valid()));
        for (var fairing : fairings) {
            if (fairing.valid()) {
                fairing.assignLobes(design, lobeSides);
                if (diagnoseFairings) {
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

    /** Keep cached meshes for the sections outside the edit and its model-neighbor range. */
    private static List<Section> sections(List<HullBlock> blocks, List<Section> previous) {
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
            if (existing != null) {
                return existing;
            }
            int y = entry.getKey().getY() * SECTION_SIZE - MODEL_NEIGHBOR_RANGE;
            return new Section(key, new PartBlockView(key.blocks, key.neighbors, y, SECTION_SIZE + 2 * MODEL_NEIGHBOR_RANGE));
        }).toList();
    }

    private static BlockPos sectionAt(BlockPos pos) {
        return new BlockPos(Math.floorDiv(pos.getX(), SECTION_SIZE), Math.floorDiv(pos.getY(), SECTION_SIZE),
                Math.floorDiv(pos.getZ(), SECTION_SIZE));
    }

    private record Section(SectionKey key, PartBlockView view) {}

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
        for (var section : sections) {
            var key = section.key();
            PartMeshRenderer.renderBlocks(section.view(), key, key.blocks.size() + key.neighbors.size(), pose,
                    buffers, LightTexture.FULL_BRIGHT);
        }
        PartMeshRenderer.renderSmoothTanks(appearance.tanks(), pose, buffers, node -> LightTexture.FULL_BRIGHT);
        for (var node : fairingNodes) {
            PartMeshRenderer.renderFairing(node, pose, buffers, LightTexture.FULL_BRIGHT);
        }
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
        noseObstructions.forEach(pos -> AssemblyViewport.renderBox(pose, lines, new AABB(pos).inflate(0.006), 0xFFFF6672));
    }

    void renderArrows(PoseStack pose, VertexConsumer lines) {
        for (var arrow : arrows) {
            var ejection = arrow.ejection();
            var direction = ejection.direction();
            var span = arrow.span();
            if (Math.abs(direction.dot(span)) > 0.99) {
                span = Vec3.atLowerCornerOf((span.x == 0 ? Direction.EAST : Direction.UP).getNormal());
            }
            var tip = ejection.center().add(direction.scale(arrow.length()));
            var head = tip.subtract(direction.scale(arrow.length() * 0.28));
            var wing = span.scale(arrow.length() * 0.16);
            int color = color(ejection.node());
            arrowLine(pose, lines, ejection.center(), tip, color);
            arrowLine(pose, lines, tip, head.add(wing), color);
            arrowLine(pose, lines, tip, head.subtract(wing), color);
        }
    }

    private static void arrowLine(PoseStack pose, VertexConsumer lines, Vec3 start, Vec3 end, int color) {
        var normal = end.subtract(start).normalize();
        lines.addVertex(pose.last(), (float) start.x, (float) start.y, (float) start.z).setColor(color)
                .setNormal(pose.last(), (float) normal.x, (float) normal.y, (float) normal.z);
        lines.addVertex(pose.last(), (float) end.x, (float) end.y, (float) end.z).setColor(color)
                .setNormal(pose.last(), (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private record Arrow(HullFairings.Ejection ejection, Vec3 span, double length) {}

    private record Edge(BlockPos start, Direction along, int node) {}
}
