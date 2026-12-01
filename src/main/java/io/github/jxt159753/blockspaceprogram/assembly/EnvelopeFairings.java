package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.PayloadExtent;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Fits a two-piece shell over the component across each fairing base's top cut. */
final class EnvelopeFairings {
    private EnvelopeFairings() {}

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, BlockPos origin,
            Map<BlockPos, Axis> seams) {
        var bases = structure.entrySet().stream().filter(entry -> isBase(entry.getValue())).toList();
        if (bases.isEmpty()) {
            return new Result(design, null);
        }
        var joints = joints(design, structure, origin);
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var material = ShellMaterial.get(Kind.FAIRING);
        Problem problem = null;
        for (var base : bases) {
            var id = base.getKey().subtract(origin);
            var joint = joints.get(id);
            String error;
            if (separationNormal(base.getValue()) != Direction.UP) {
                error = "hull_envelope_up";
            } else if (joint == null) {
                error = "hull_envelope_empty";
            } else {
                error = fit(design, joint, id, seams.get(id), nodes, links, material);
            }
            if (error != null && problem == null) {
                problem = new Problem(error, base.getKey());
            }
        }
        return new Result(new ShipDesign(nodes, links, design.stageCount()), problem);
    }

    private static Map<BlockPos, Joint> joints(ShipDesign design, Map<BlockPos, BlockState> structure, BlockPos origin) {
        var result = new HashMap<BlockPos, Joint>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (!link.separable()) {
                continue;
            }
            var first = design.nodes().get(link.first().node());
            if (link.cutFaces().isEmpty()) {
                var second = design.nodes().get(link.second().node());
                var support = first.hull() != null ? link.first() : link.second();
                var hull = design.nodes().get(support.node());
                if (hull.hull() != null && (first.part() != null || second.part() != null)
                        && support.normal() == Direction.UP) {
                    var base = BlockPos.containing(hull.point(support.anchor()).relative(Direction.DOWN, 0.5));
                    if (isBase(structure.get(origin.offset(base)))) {
                        result.putIfAbsent(base, new Joint(i, support.node(), link.other(support.node())));
                    }
                }
                continue;
            }
            for (var face : link.cutFaces()) {
                if (face.normal().getAxis() != Axis.Y) {
                    continue;
                }
                boolean firstBelow = face.normal() == Direction.UP;
                var base = first.hullOrigin().offset(firstBelow ? face.block() : face.block().below());
                if (isBase(structure.get(origin.offset(base)))) {
                    var support = firstBelow ? link.first().node() : link.second().node();
                    result.putIfAbsent(base, new Joint(i, support, link.other(support)));
                }
            }
        }
        return result;
    }

    @Nullable
    private static String fit(ShipDesign design, Joint joint, BlockPos base, @Nullable Axis seam,
            List<Node> nodes, List<Link> links, ShellMaterial material) {
        var payload = design.components(Set.of(joint.link())).stream().filter(group -> group.contains(joint.payload()))
                .findFirst().orElseThrow();
        if (payload.contains(joint.support())) {
            return "hull_envelope_bypass";
        }
        var axis = Vec3.atBottomCenterOf(base.above());
        var cargo = new ArrayList<PayloadExtent>();
        for (int index : payload) {
            var node = design.nodes().get(index);
            if (node.hull() != null) {
                var origin = node.hullOrigin();
                node.hull().forEachBlock((pos, state) -> cargo.add(extent(new AABB(origin.offset(pos)), axis)));
            } else if (node.part() != null) {
                for (var block : node.part().blocks()) {
                    if (!block.state().isAir()) {
                        cargo.add(extent(node.transform(new AABB(block.pos())), axis));
                    }
                }
            }
        }
        if (cargo.isEmpty()) {
            return "hull_envelope_empty";
        }
        if (cargo.stream().anyMatch(extent -> extent.bottom() < 0)) {
            return "hull_envelope_below";
        }
        if (nodes.size() + 2 > ShipDesign.MAX_ASSEMBLY_NODES) {
            return "hull_envelope_node_limit";
        }
        var support = design.nodes().get(joint.support());
        var profile = RevolvedProfile.fairing(deckRadius(support, base, axis), cargo);
        var shell = RevolvedShell.create(Kind.FAIRING, profile, material);
        var radial = HullFairings.ejectionAxis(Direction.UP, seam) == Axis.X ? Direction.EAST : Direction.SOUTH;
        var parent = new Endpoint(joint.support(), -1, Direction.UP, support.pose().localPoint(axis));
        for (var side : List.of(radial, radial.getOpposite())) {
            var pose = new PartPose(PartPose.snap(axis), PartPose.align(Direction.UP, Direction.SOUTH, Direction.UP, side));
            links.add(new Link(parent, new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, true, 0));
            nodes.add(new Node(null, pose, -1, -1, null, shell));
        }
        return null;
    }

    private static double deckRadius(Node support, BlockPos base, Vec3 axis) {
        var top = new ArrayList<BlockPos>();
        var below = new ArrayList<BlockPos>();
        var origin = support.hullOrigin();
        support.hull().forEachBlock((pos, state) -> {
            var cell = origin.offset(pos);
            if (!HullFairings.isPanel(state) && InterstageShroudBlock.supportFace(state) == null) {
                if (cell.getY() == base.getY()) {
                    top.add(cell);
                } else if (cell.getY() == base.getY() - 1) {
                    below.add(cell);
                }
            }
        });
        // A base placed on top of a deck can stand one block above its surrounding rim.
        var deck = top.size() == 1 && !below.isEmpty() ? below : top;
        return deck.stream().mapToDouble(pos -> extent(new AABB(pos), axis).radius()).max().orElseThrow();
    }

    private static PayloadExtent extent(AABB box, Vec3 axis) {
        double x = Math.max(Math.abs(box.minX - axis.x), Math.abs(box.maxX - axis.x));
        double z = Math.max(Math.abs(box.minZ - axis.z), Math.abs(box.maxZ - axis.z));
        return new PayloadExtent(box.minY - axis.y, box.maxY - axis.y, Math.hypot(x, z));
    }

    static boolean isLobe(Node node) {
        return node.shell() != null && node.shell().kind() == Kind.FAIRING;
    }

    private static boolean isBase(@Nullable BlockState state) {
        return state != null && state.is(BlockSpaceProgram.FAIRING_BASE.get());
    }

    static List<HullFairings.Group> groups(ShipDesign design) {
        var pairs = new LinkedHashMap<Endpoint, List<Integer>>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            boolean first = isLobe(design.nodes().get(link.first().node()));
            boolean second = isLobe(design.nodes().get(link.second().node()));
            if (link.separable() && first != second) {
                var support = first ? link.second() : link.first();
                pairs.computeIfAbsent(support, key -> new ArrayList<>()).add(i);
            }
        }
        var groups = new ArrayList<HullFairings.Group>();
        pairs.forEach((support, links) -> {
            if (links.size() == 2) {
                var parent = design.nodes().get(support.node());
                var axis = parent.pose().rotation().rotate(support.normal());
                var members = links.stream().map(i -> design.links().get(i).other(support.node())).toList();
                groups.add(new HullFairings.Group(members, links, support.node(), axis, parent.point(support.anchor()),
                        null, List.of()));
            }
        });
        return groups;
    }

    record Result(ShipDesign design, @Nullable Problem problem) {}
    record Problem(String key, BlockPos block) {}
    private record Joint(int link, int support, int payload) {}
}
