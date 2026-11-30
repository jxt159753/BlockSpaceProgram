package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly.Partition;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class HullFairings {
    static final TagKey<Block> PANELS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "fairings"));
    private static final Direction[] SIDES = Direction.values();

    private HullFairings() {}

    static boolean isPanel(@Nullable BlockState state) {
        return state != null && state.is(PANELS);
    }

    static Partition split(Map<BlockPos, BlockState> structure, Partition hull) {
        var unseen = new LinkedHashSet<BlockPos>();
        structure.forEach((pos, state) -> {
            if (isPanel(state)) {
                unseen.add(pos);
            }
        });
        while (!unseen.isEmpty()) {
            var panels = flood(unseen, null);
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
            var lobes = supports.size() == 1 && axis != null ? divide(panels, axis) : List.of(panels);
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
        return hull;
    }

    private static List<List<BlockPos>> divide(List<BlockPos> panels, Direction axis) {
        var bounds = panels.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        var plane = SplitPlane.of(axis, bounds);
        var unseen = new LinkedHashSet<>(panels);
        var lobes = new ArrayList<List<BlockPos>>();
        while (!unseen.isEmpty()) {
            lobes.add(flood(unseen, plane));
        }
        return lobes;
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
            if (hull != null && hull.blocksMatch(HullFairings::isPanel)) {
                panels.set(i);
            }
        }
        if (panels.isEmpty()) {
            return List.of();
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
            return new Group(nodes, links, -1, null, Vec3.ZERO, error, contacts);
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

        public void assignOutlineColors(ShipDesign design, int[] colors) {
            var bounds = nodes.stream().map(node -> design.nodes().get(node).bounds()).reduce(AABB::minmax).orElseThrow();
            var plane = SplitPlane.of(axis, bounds);
            int[] representatives = {-1, -1};
            for (int node : nodes) {
                int lobe = plane.firstLobe(firstBlock(design.nodes().get(node))) ? 0 : 1;
                if (representatives[lobe] == -1) {
                    representatives[lobe] = node;
                }
                colors[node] = representatives[lobe];
            }
        }
    }

    private record SplitPlane(Axis seam, Axis side, Vec3 center) {
        static SplitPlane of(Direction axis, AABB bounds) {
            var seam = axis.getAxis() == Axis.X ? Axis.Y : Axis.X;
            var side = axis.getAxis() == Axis.Z ? Axis.Y : Axis.Z;
            return new SplitPlane(seam, side, bounds.getCenter());
        }

        boolean firstLobe(BlockPos block) {
            double across = side.choose(block.getX(), block.getY(), block.getZ()) + 0.5 - side.choose(center.x, center.y, center.z);
            // The positive seam ray and the axis itself belong to the first semicircle.
            return across > 0 || across == 0
                    && seam.choose(block.getX(), block.getY(), block.getZ()) + 0.5 >= seam.choose(center.x, center.y, center.z);
        }
    }
}
