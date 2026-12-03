package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.Partition;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector4d;

public final class HullFairings {
    public static final TagKey<Block> PANELS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fairings"));
    private static final Direction[] SIDES = Direction.values();

    private HullFairings() {}

    static boolean isPanel(@Nullable BlockState state) {
        return state != null && state.is(PANELS);
    }

    static List<PanelGroup> panelGroups(Map<BlockPos, BlockState> structure) {
        var unseen = new LinkedHashSet<BlockPos>();
        structure.forEach((pos, state) -> {
            if (isPanel(state)) {
                unseen.add(pos);
            }
        });
        var groups = new ArrayList<PanelGroup>();
        var claimed = new HashSet<BlockPos>();
        for (var panel : unseen) {
            var above = panel.above();
            if (NoseConeBlock.isMarker(structure.get(above))) {
                claimed.add(above);
            }
        }
        while (!unseen.isEmpty()) {
            var panels = flood(unseen, null);
            var columns = SmoothFairingHulls.columns(panels, structure);
            var noses = SmoothFairingHulls.noses(panels, columns, structure);
            var attachments = new HashMap<BlockPos, BlockPos>();
            for (var panel : panels) {
                var above = panel.above();
                if (NoseConeBlock.isMarker(structure.get(above))) {
                    attachments.put(above, panel);
                }
            }
            noses.forEach((shell, marker) -> {
                if (claimed.add(marker)) {
                    var top = shell.layers().getLast();
                    attachments.put(marker, new BlockPos(top.minX(), top.y(), top.minZ()));
                }
            });
            groups.add(new PanelGroup(panels, columns, noses, attachments));
        }
        return groups;
    }

    static Partition split(Map<BlockPos, BlockState> structure, Partition hull, BlockPos origin,
            Map<BlockPos, Axis> seams, List<PanelGroup> groups, int maxNoseHeight) {
        for (var group : groups) {
            var panels = group.panels();
            var contacts = new ArrayList<CutFace>();
            var supports = new HashSet<Integer>();
            for (var panel : panels) {
                for (var side : SIDES) {
                    var neighbor = panel.relative(side);
                    var support = hull.owners().get(neighbor);
                    if (support != null) {
                        supports.add(support);
                        contacts.add(new CutFace(neighbor, side.getOpposite()));
                    }
                }
            }
            var axis = dominantNormal(contacts);
            var id = panels.stream().min(BlockPos::compareTo).orElseThrow().subtract(origin);
            var plane = supports.size() == 1 && axis != null ? splitPlane(panels, axis, seams.get(id)) : null;
            var lobes = plane == null ? List.of(panels) : divide(panels, plane);
            // Keep the real contacts in the preview graph even when assembly will be rejected.
            for (var lobe : lobes) {
                int owner = hull.regions().size();
                var region = HashMap.<BlockPos, BlockState>newHashMap(lobe.size());
                for (var panel : lobe) {
                    region.put(panel, structure.get(panel));
                    hull.owners().put(panel, owner);
                }
                hull.regions().add(region);
            }
            if (plane != null && lobes.size() >= 2) {
                SmoothFairingHulls.addSlices(group, plane, origin, structure, hull.owners(), hull.fairingSlices(),
                        hull.absorbedNoses(), maxNoseHeight);
            }
            for (var contact : contacts) {
                HullAssembly.addCut(hull, contact);
            }
            for (var panel : panels) {
                int owner = hull.owners().get(panel);
                for (var side : SIDES) {
                    var neighbor = panel.relative(side);
                    var other = hull.owners().get(neighbor);
                    if (other != null && other > owner && isPanel(structure.get(neighbor))) {
                        HullAssembly.addCut(hull, new CutFace(panel, side));
                    }
                }
            }
        }
        for (var group : groups) {
            group.attachments().forEach((marker, anchor) -> {
                int owner = hull.owners().get(anchor);
                hull.owners().put(marker, owner);
                hull.regions().get(owner).put(marker, structure.get(marker));
            });
        }
        return hull;
    }

    private static SplitPlane splitPlane(List<BlockPos> panels, Direction axis, @Nullable Axis seam) {
        var bounds = panels.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        seam = seam(axis, seam);
        return new SplitPlane(seam, ejectionAxis(axis, seam), bounds.getCenter());
    }

    private static List<List<BlockPos>> divide(List<BlockPos> panels, SplitPlane plane) {
        var unseen = new LinkedHashSet<>(panels);
        var lobes = new ArrayList<List<BlockPos>>();
        while (!unseen.isEmpty()) {
            lobes.add(flood(unseen, plane));
        }
        return lobes;
    }

    static Axis seam(Direction axis, @Nullable Axis requested) {
        if (requested != null && requested != axis.getAxis()) {
            return requested;
        }
        return axis.getAxis() == Axis.X ? Axis.Y : Axis.X;
    }

    public static Axis ejectionAxis(Direction axis, @Nullable Axis seam) {
        var selected = seam(axis, seam);
        return switch (axis.getAxis()) {
            case X -> selected == Axis.Y ? Axis.Z : Axis.Y;
            case Y -> selected == Axis.X ? Axis.Z : Axis.X;
            case Z -> selected == Axis.X ? Axis.Y : Axis.X;
        };
    }

    public static Component ejectionMessage(Axis direction) {
        return Component.translatable(switch (direction) {
            case X -> "assembly.blockspaceprogram.fairing_east_west";
            case Y -> "assembly.blockspaceprogram.fairing_up_down";
            case Z -> "assembly.blockspaceprogram.fairing_north_south";
        });
    }

    private static List<BlockPos> flood(LinkedHashSet<BlockPos> unseen, @Nullable SplitPlane plane) {
        var start = unseen.removeFirst();
        boolean first = plane == null || plane.firstLobe(start);
        var pending = new ArrayDeque<BlockPos>();
        var cells = new ArrayList<BlockPos>();
        pending.add(start);
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            cells.add(pos);
            for (var side : SIDES) {
                var neighbor = pos.relative(side);
                if ((plane == null || plane.firstLobe(neighbor) == first) && unseen.remove(neighbor)) {
                    pending.add(neighbor);
                }
            }
        }
        return cells;
    }

    /** Recover fairings from saved hull nodes and links, without repartitioning the ship. */
    public static List<Group> groups(ShipDesign design) {
        var panels = new BitSet(design.nodes().size());
        for (int i = 0; i < design.nodes().size(); i++) {
            var hull = design.nodes().get(i).hull();
            if (hull != null && hull.blocksMatch(state -> isPanel(state) || NoseConeBlock.isMarker(state))
                    && !hull.blocksMatch(NoseConeBlock::isMarker)) {
                panels.set(i);
            }
        }
        if (panels.isEmpty()) {
            return EnvelopeFairings.groups(design);
        }
        var outside = new HashSet<Integer>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (!isHullCut(link) || !panels.get(link.first().node()) || !panels.get(link.second().node())) {
                outside.add(i);
            }
        }
        var groups = design.components(outside).stream().filter(nodes -> panels.get(nodes.getFirst())).toList();
        int[] groupByNode = new int[design.nodes().size()];
        Arrays.fill(groupByNode, -1);
        var groupLinks = new ArrayList<List<Integer>>();
        for (int i = 0; i < groups.size(); i++) {
            for (int node : groups.get(i)) {
                groupByNode[node] = i;
            }
            groupLinks.add(new ArrayList<>());
        }
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            int group = Math.max(groupByNode[link.first().node()], groupByNode[link.second().node()]);
            if (group >= 0) {
                groupLinks.get(group).add(i);
            }
        }
        var result = new ArrayList<Group>();
        for (int i = 0; i < groups.size(); i++) {
            result.add(group(design, panels, groups.get(i), groupLinks.get(i)));
        }
        result.addAll(EnvelopeFairings.groups(design));
        return result;
    }

    private static Group group(ShipDesign design, BitSet panels, List<Integer> nodes, List<Integer> links) {
        var supports = new HashSet<Integer>();
        var contacts = new ArrayList<CutFace>();
        var bakedContacts = new ArrayList<CutFace>();
        for (int index : links) {
            var link = design.links().get(index);
            boolean firstIsPanel = panels.get(link.first().node());
            var panel = firstIsPanel ? link.first() : link.second();
            var other = firstIsPanel ? link.second() : link.first();
            if (panels.get(other.node())) {
                continue;
            }
            var first = design.nodes().get(link.first().node());
            if (isHullCut(link)) {
                supports.add(other.node());
                for (var face : link.cutFaces()) {
                    var block = first.hullOrigin().offset(face.block());
                    contacts.add(firstIsPanel ? new CutFace(block.relative(face.normal()), face.normal().getOpposite())
                            : new CutFace(block, face.normal()));
                }
            } else if (design.nodes().get(other.node()).part() != null) {
                var point = design.nodes().get(panel.node()).point(panel.anchor());
                bakedContacts.add(new CutFace(BlockPos.containing(point.relative(panel.normal(), -0.5)), panel.normal()));
            }
        }
        if (!bakedContacts.isEmpty()) {
            return new Group(nodes, links, -1, null, Vec3.ZERO, "hull_fairing_baked_part", bakedContacts);
        }
        if (supports.isEmpty()) {
            return new Group(nodes, links, -1, null, Vec3.ZERO, "hull_fairing_no_support",
                    List.of(new CutFace(firstBlock(design.nodes().get(nodes.getFirst())), Direction.DOWN)));
        }
        if (supports.size() > 1) {
            return new Group(nodes, links, -1, null, Vec3.ZERO, "hull_fairing_multiple_supports", contacts);
        }
        var axis = dominantNormal(contacts);
        if (axis == null || nodes.size() < 2) {
            String error = axis == null ? "hull_fairing_axis_tie" : "hull_fairing_one_lobe";
            return new Group(nodes, links, -1, axis, Vec3.ZERO, error, contacts);
        }
        // On a stepped support, average the planes of the bottom faces with the dominant normal.
        var base = Vec3.ZERO;
        int bottomFaces = 0;
        for (var contact : contacts) {
            if (contact.normal() == axis) {
                base = base.add(contact.center());
                bottomFaces++;
            }
        }
        return new Group(nodes, links, supports.iterator().next(), axis, base.scale(1.0 / bottomFaces), null, List.of());
    }

    private static boolean isHullCut(Link link) {
        return link.separable() && !link.cutFaces().isEmpty();
    }

    private static BlockPos firstBlock(Node node) {
        return node.hullOrigin().offset(node.hull().firstBlock());
    }

    static ShipDesign retainStages(ShipDesign staged, ShipDesign rebuilt, Group previous, Group next) {
        var oldIndices = new HashMap<Node, Integer>();
        for (int i = 0; i < staged.nodes().size(); i++) {
            var node = staged.nodes().get(i);
            oldIndices.put(node.reframe(node.pose(), stage -> 0), i);
        }
        int[] newIndices = new int[staged.nodes().size()];
        Arrays.fill(newIndices, -1);
        var nodes = new ArrayList<Node>(rebuilt.nodes().size());
        int stageCount = staged.stageCount();
        for (int i = 0; i < rebuilt.nodes().size(); i++) {
            var node = rebuilt.nodes().get(i);
            var oldIndex = oldIndices.get(node.reframe(node.pose(), stage -> 0));
            if (oldIndex != null) {
                newIndices[oldIndex] = i;
                node = staged.nodes().get(oldIndex);
            }
            nodes.add(node);
            stageCount = Math.max(stageCount, 1 + Math.max(node.engineStage(), node.parachuteStage()));
        }

        var oldStages = new HashMap<Link, Integer>();
        for (var link : staged.links()) {
            int first = newIndices[link.first().node()];
            int second = newIndices[link.second().node()];
            if (first >= 0 && second >= 0) {
                oldStages.put(link.withNodes(first, second).withStage(0), link.separationStage());
            }
        }
        var fairingLinks = Set.copyOf(next.links());
        int fairingStage = staged.links().get(previous.links().getFirst()).separationStage();
        var links = new ArrayList<Link>(rebuilt.links().size());
        for (int i = 0; i < rebuilt.links().size(); i++) {
            var link = rebuilt.links().get(i);
            int stage = fairingLinks.contains(i) ? fairingStage
                    : oldStages.getOrDefault(link.withStage(0), link.separationStage());
            links.add(link.withStage(stage));
            stageCount = Math.max(stageCount, stage + 1);
        }
        return new ShipDesign(nodes, links, stageCount);
    }

    @Nullable
    private static Direction dominantNormal(List<CutFace> contacts) {
        int[] counts = new int[SIDES.length];
        for (var contact : contacts) {
            counts[contact.normal().ordinal()]++;
        }
        Direction best = null;
        int maximum = 0;
        for (var side : SIDES) {
            int count = counts[side.ordinal()];
            if (count > maximum) {
                best = side;
                maximum = count;
            } else if (count == maximum) {
                best = null;
            }
        }
        return best;
    }

    public record Group(List<Integer> nodes, List<Integer> links, int support, @Nullable Direction axis, Vec3 base,
                        @Nullable String error, List<CutFace> warnings) {
        public boolean valid() {
            return error == null;
        }

        public boolean isEnvelope(ShipDesign design) {
            return EnvelopeFairings.isLobe(design.nodes().get(nodes.getFirst()));
        }

        /** The base or lowest shell block position in the layout's frame. */
        public BlockPos id(ShipDesign design) {
            if (isEnvelope(design)) {
                return BlockPos.containing(base.relative(axis, -0.5));
            }
            return nodes.stream().map(design.nodes()::get)
                    .map(node -> node.hullOrigin().offset(node.hull().minimumBlock()))
                    .min(BlockPos::compareTo).orElseThrow();
        }

        public void assignLobes(ShipDesign design, int[] lobes) {
            if (isEnvelope(design)) {
                lobes[nodes.getFirst()] = 0;
                lobes[nodes.getLast()] = 1;
                return;
            }
            // Every saved cut between panel nodes crosses the seam, including after a blueprint is rotated.
            for (int node : nodes) {
                lobes[node] = -1;
            }
            var pending = new ArrayDeque<Integer>();
            int start = nodes.getFirst();
            lobes[start] = 0;
            pending.add(start);
            while (!pending.isEmpty()) {
                int node = pending.remove();
                for (int index : links) {
                    var link = design.links().get(index);
                    int other = link.other(node);
                    if (other >= 0 && other != support && lobes[other] < 0 && isHullCut(link)) {
                        lobes[other] = 1 - lobes[node];
                        pending.add(other);
                    }
                }
            }
        }

        public List<Ejection> ejections(ShipDesign design) {
            var bodies = nodes.stream().map(index -> previewBody(design.nodes().get(index))).toList();
            var radials = FairingSeparation.radials(new Vector3d(axis.getStepX(), axis.getStepY(), axis.getStepZ()), bodies);
            var result = new ArrayList<Ejection>(nodes.size());
            for (int i = 0; i < nodes.size(); i++) {
                var center = bodies.get(i).offset();
                var radial = radials.get(i).radial();
                int node = nodes.get(i);
                Vec3 direction = radial.lengthSquared() > 0
                        ? new Vec3(radial.x(), radial.y(), radial.z()) : fallbackDirection(design, node);
                result.add(new Ejection(node, new Vec3(center.x(), center.y(), center.z()), direction));
            }
            return result;
        }

        int fallbackLink(ShipDesign design, int node) {
            var adjacent = links.stream().filter(index -> design.links().get(index).other(node) >= 0).toList();
            return adjacent.stream().filter(index -> design.links().get(index).other(node) == support)
                    .findFirst().orElse(adjacent.getFirst());
        }

        private Vec3 fallbackDirection(ShipDesign design, int node) {
            var link = design.links().get(fallbackLink(design, node));
            var first = design.nodes().get(link.first().node());
            var normal = first.pose().rotation().rotate(link.first().normal());
            return Vec3.atLowerCornerOf((link.first().node() == node ? normal.getOpposite() : normal).getNormal());
        }
    }

    private static FairingSeparation.Body previewBody(Node node) {
        if (node.shell() != null) {
            var sample = node.shell().sampleCenter();
            var center = node.point(new Vec3(sample.x(), sample.y(), sample.z()));
            return new FairingSeparation.Body(new Vector3d(center.x, center.y, center.z),
                    ShipFlightState.flightDryMass(node.dryMass()));
        }
        var moment = new Vector4d();
        node.hull().forEach((pos, material) -> {
            double mass = material.mass() + material.fuelCapacity();
            moment.add((pos.getX() + 0.5) * mass, (pos.getY() + 0.5) * mass, (pos.getZ() + 0.5) * mass, mass);
        });
        for (var cavity : node.hull().fuelCavities()) {
            for (var column : cavity.columns()) {
                double mass = cavity.capacityPerCell() * column.height();
                var center = column.center();
                moment.add(center.x * mass, center.y * mass, center.z * mass, mass);
            }
        }
        if (moment.w == 0) {
            var center = Vec3.atCenterOf(firstBlock(node));
            return new FairingSeparation.Body(new Vector3d(center.x, center.y, center.z), ShipFlightState.flightDryMass(0));
        }
        var center = node.point(new Vec3(moment.x / moment.w, moment.y / moment.w, moment.z / moment.w));
        return new FairingSeparation.Body(new Vector3d(center.x, center.y, center.z), moment.w);
    }

    public record Ejection(int node, Vec3 center, Vec3 direction) {}

    record PanelGroup(List<BlockPos> panels, List<Shell> columns, Map<Shell, BlockPos> noses,
                      Map<BlockPos, BlockPos> attachments) {}

    record SplitPlane(Axis seam, Axis side, Vec3 center) {
        boolean firstLobe(BlockPos block) {
            double across = side.choose(block.getX(), block.getY(), block.getZ()) + 0.5 - side.choose(center.x, center.y, center.z);
            // The positive seam ray and the axis itself belong to the first semicircle.
            return across > 0 || across == 0
                    && seam.choose(block.getX(), block.getY(), block.getZ()) + 0.5 >= seam.choose(center.x, center.y, center.z);
        }
    }
}
