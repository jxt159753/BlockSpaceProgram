package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Numbering and the rigid segments at assembly pose. All non-joint edges are rigid here. */
public final class ShipJoints {
    static final int MAX_HIGHLIGHTS = 256;

    private ShipJoints() {}

    public record Connection(int number, int link, int base, int active, ShipJoint joint) {
        /** Only a carriage carries its motor along the moving side of the cut. */
        public int motorNode(ShipDesign design) {
            boolean carriage = joint.performance().kind() == JointPerformance.Kind.LINEAR
                    && joint.axis().getAxis() != design.links().get(link).first().normal().getAxis();
            return carriage ? active : base;
        }
    }

    public record Reading(int number, double position, double target, double speed, double rpm,
                          boolean moving, boolean locked) {}

    public static List<Connection> connections(ShipDesign design) {
        var connections = new ArrayList<Connection>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (link.joint() != null) {
                boolean firstIsBase = link.joint().firstIsBase();
                connections.add(new Connection(connections.size() + 1, i,
                        firstIsBase ? link.first().node() : link.second().node(),
                        firstIsBase ? link.second().node() : link.first().node(), link.joint()));
            }
        }
        return List.copyOf(connections);
    }

    /** The component containing node zero is first. */
    public static List<List<Integer>> segments(ShipDesign design) {
        return design.components(activeLinks(design));
    }

    static int[] segmentIndices(ShipDesign design) {
        int[] component = new int[design.nodes().size()];
        var segments = segments(design);
        for (int i = 0; i < segments.size(); i++) {
            for (int node : segments.get(i)) {
                component[node] = i;
            }
        }
        return component;
    }

    static Set<Integer> activeLinks(ShipDesign design) {
        var links = new HashSet<Integer>();
        for (int i = 0; i < design.links().size(); i++) {
            if (design.links().get(i).joint() != null) {
                links.add(i);
            }
        }
        return links;
    }

    static int configuredLimit() {
        return ShipServerConfig.SPEC.isLoaded() ? ShipServerConfig.MAX_JOINTS.get() : ShipServerConfig.DEFAULT_MAX_JOINTS;
    }

    @Nullable
    static Problem check(ShipDesign design, int limit) {
        var connections = connections(design);
        if (connections.isEmpty()) {
            return null;
        }
        int[] component = segmentIndices(design);
        int[] parents = new int[component.length];
        Arrays.setAll(parents, i -> i);
        for (var connection : connections) {
            int base = component[connection.base()];
            int active = component[connection.active()];
            if (base == active) {
                return new Problem(message("joint_bypass"), bypass(design, connection));
            }
            int first = root(parents, base);
            int second = root(parents, active);
            if (first == second) {
                return new Problem(message("joint_cycle"), faces(design, design.links().get(connection.link())));
            }
            parents[second] = first;
        }
        return connections.size() > limit ? new Problem(message("joint_limit", connections.size(), limit),
                faces(design, design.links().get(connections.get(limit).link()))) : null;
    }

    private static int root(int[] parents, int index) {
        while (parents[index] != index) {
            index = parents[index];
        }
        return index;
    }

    private static List<CutFace> bypass(ShipDesign design, Connection connection) {
        var branches = ShipDesign.tree(design.links(), connection.base(), activeLinks(design), new boolean[design.nodes().size()]);
        var byNode = new ShipDesign.Branch[design.nodes().size()];
        branches.forEach(branch -> byNode[branch.node()] = branch);
        var highlight = new ArrayList<CutFace>();
        for (int node = connection.active(); node != connection.base(); node = byNode[node].parent()) {
            highlight.addAll(faces(design, design.links().get(byNode[node].link())));
        }
        return highlight;
    }

    private static List<CutFace> faces(ShipDesign design, Link link) {
        var side = link.first();
        var node = design.nodes().get(side.node());
        if (!link.cutFaces().isEmpty()) {
            var origin = node.hullOrigin();
            return link.cutFaces().stream().map(face -> new CutFace(origin.offset(face.block()), face.normal())).toList();
        }
        var normal = node.pose().rotation().rotate(side.normal());
        var cell = BlockPos.containing(node.point(side.anchor()).relative(normal, -0.5));
        return List.of(new CutFace(cell, normal));
    }

    static Component message(String key, Object... arguments) {
        return Component.translatable("assembly.blockspaceprogram." + key, arguments);
    }

    record Problem(Component message, List<CutFace> faces) {
        Problem {
            faces = List.copyOf(faces.subList(0, Math.min(faces.size(), MAX_HIGHLIGHTS)));
        }
    }
}
