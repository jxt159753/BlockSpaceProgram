package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Arrow;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Frame;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Ghost;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Severity;
import io.github.jxt159753.blockspaceprogram.assembly.HullFairings.WorldFit;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Branch;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.HullLayerRadius.Cell;
import io.github.jxt159753.blockspaceprogram.part.HullLayerRadius;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.PayloadExtent;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Fits a two-piece shell over the component across each fairing base's top cut. */
final class EnvelopeFairings {
    private EnvelopeFairings() {}

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, BlockPos origin,
            Map<BlockPos, Axis> seams, HullAssembly.Partition partition, ShellMaterial material, NoseConeStyles.Settings styles) {
        return attach(design, structure, origin, seams, partition, material, styles, null);
    }

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, BlockPos origin,
            Map<BlockPos, Axis> seams, HullAssembly.Partition partition, ShellMaterial material, NoseConeStyles.Settings styles,
            @Nullable Map<BlockPos, WorldFit> previous) {
        var bases = structure.entrySet().stream().filter(entry -> isBase(entry.getValue())).toList();
        if (bases.isEmpty()) {
            return new Result(design, List.of(), Map.of());
        }
        Map<BlockPos, WorldFit> world = previous == null ? Map.of() : new HashMap<>();
        var joints = joints(design, structure, origin);
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var diagnostics = new ArrayList<AssemblyDiagnostic>();
        for (var base : bases) {
            var position = base.getKey();
            var id = position.subtract(origin);
            var joint = joints.get(id);
            var direction = separationNormal(base.getValue());
            boolean report = previous != null || diagnostics.size() < AssemblyDiagnostic.MAX_ENTRIES;
            AssemblyDiagnostic error = null;
            WorldFit result = null;
            if (direction != Direction.UP) {
                if (report) {
                    error = new AssemblyDiagnostic(Severity.ERROR, message("up"), List.of(id), List.of(), null,
                            new Arrow(Vec3.atCenterOf(id), direction, 1), null);
                }
            } else if (partition.owners().get(position).equals(partition.owners().get(position.above()))) {
                if (report) {
                    var path = HullAssembly.shortestBypass(partition, position.above(), position);
                    error = new AssemblyDiagnostic(Severity.ERROR, message("same_section"), path.stream()
                            .limit(MarkerShellAssembly.MAX_HIGHLIGHTS).map(cell -> cell.subtract(origin)).toList(),
                            List.of(new CutFace(id, Direction.UP)));
                }
            } else if (joint == null) {
                error = empty(id);
            } else {
                var style = base.getValue().getValue(NoseConeBlock.STYLE);
                result = fit(design, joint, id, nodes.size(), material, style, styles.values(style), report,
                        previous == null ? null : previous.get(position));
                error = result.diagnostic;
                if (result.shell() != null) {
                    attachLobes(design, joint, id, seams.get(id), nodes, links, result.shell());
                }
            }
            if (previous != null) {
                world.put(position, result != null ? result : invalid(error));
            } else if (report && error != null) {
                diagnostics.add(error);
            }
        }
        return new Result(new ShipDesign(nodes, links, design.stageCount()), diagnostics, world);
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

    private static WorldFit invalid(@Nullable AssemblyDiagnostic diagnostic) {
        return new WorldFit(null, null, diagnostic);
    }

    private static WorldFit fit(ShipDesign design, Joint joint, BlockPos base, int nodeCount, ShellMaterial material,
            NoseConeBlock.Style style, NoseConeStyles.Values values, boolean report, @Nullable WorldFit previous) {
        var cuts = ShipJoints.activeLinks(design);
        cuts.add(joint.link());
        var payload = design.tree(joint.payload(), cuts);
        if (payload.stream().anyMatch(branch -> branch.node() == joint.support())) {
            return invalid(report ? bypass(design, payload, joint.support()) : null);
        }
        var axis = Vec3.atBottomCenterOf(base.above());
        var cargo = new ArrayList<AABB>();
        for (var branch : payload) {
            var node = design.nodes().get(branch.node());
            if (node.hull() != null) {
                var origin = node.hullOrigin();
                node.hull().forEachBlock((pos, state) -> cargo.add(new AABB(origin.offset(pos))));
            } else if (node.part() != null && node.part().proceduralTank().isEmpty()) {
                for (BlockPos block : BlockPos.betweenClosed(BlockPos.ZERO, node.part().size().offset(-1, -1, -1))) {
                    cargo.add(node.transform(new AABB(block)));
                }
            }
        }
        if (cargo.isEmpty()) {
            return invalid(empty(base));
        }
        int top = base.getY() + 1;
        var below = cargo.stream().filter(box -> box.minY < top).toList();
        if (!below.isEmpty()) {
            if (!report) {
                return invalid(null);
            }
            var bounds = cargo.stream().reduce(AABB::minmax).orElseThrow();
            var frame = new Frame(new BlockPos(Mth.floor(bounds.minX), top, Mth.floor(bounds.minZ)),
                    new BlockPos(Mth.ceil(bounds.maxX), top, Mth.ceil(bounds.maxZ)));
            return invalid(new AssemblyDiagnostic(Severity.ERROR, message("below"),
                    cells(below, top), List.of(), null, null, frame));
        }
        if (nodeCount + 2 > ShipDesign.MAX_ASSEMBLY_NODES) {
            return invalid(error("node_limit", base, ShipDesign.MAX_ASSEMBLY_NODES));
        }
        var support = design.nodes().get(joint.support());
        var input = new Input(deckRadius(support, base, axis), cargo.stream().map(box -> extent(box, axis)).toList(),
                material, style, values);
        // Connectivity changes anywhere in the hull require another partition, but often leave this payload unchanged.
        if (previous != null && input.equals(previous.input)) {
            return previous;
        }
        RevolvedProfile.FairingFit fit;
        RevolvedShell shell;
        try {
            fit = RevolvedProfile.fairing(input.radius(), input.cargo(), values.lengthRatio());
            shell = RevolvedShell.fairing(fit.profile(), material, style, values.dragCoefficient());
        } catch (IllegalArgumentException ex) {
            return invalid(error("dimensions", base));
        }
        if (!Double.isFinite(shell.mass()) || !Double.isFinite(fit.profile().volume())) {
            return invalid(error("dimensions", base));
        }
        if (fit.lift() > 0) {
            if (!report) {
                return invalid(null);
            }
            var blocked = cells(fit.blockers().stream().map(cargo::get).toList(), Integer.MAX_VALUE);
            var start = Vec3.atBottomCenterOf(blocked.stream().min(BlockPos::compareTo).orElseThrow());
            return new WorldFit(input, null, new AssemblyDiagnostic(Severity.ERROR, message("lift", fit.lift()), blocked,
                    List.of(), new Ghost(fit.profile(), style, axis), new Arrow(start, Direction.UP, fit.lift()), null));
        }
        return new WorldFit(input, shell, null);
    }

    private static void attachLobes(ShipDesign design, Joint joint, BlockPos base, @Nullable Axis seam,
            List<Node> nodes, List<Link> links, RevolvedShell shell) {
        var axis = Vec3.atBottomCenterOf(base.above());
        var support = design.nodes().get(joint.support());
        var radial = HullFairings.ejectionAxis(Direction.UP, seam) == Axis.X ? Direction.EAST : Direction.SOUTH;
        var parent = new Endpoint(joint.support(), -1, Direction.UP, support.pose().localPoint(axis));
        for (var side : List.of(radial, radial.getOpposite())) {
            var pose = new PartPose(PartPose.snap(axis), PartPose.align(Direction.UP, Direction.SOUTH, Direction.UP, side));
            links.add(new Link(parent, new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, true, 0));
            nodes.add(new Node(null, pose, -1, -1, null, shell));
        }
    }

    private static List<BlockPos> cells(List<AABB> boxes, int ceiling) {
        var cells = new LinkedHashSet<BlockPos>();
        for (var box : boxes) {
            for (var cell : WorldPartPlacement.coveredBlocks(box)) {
                if (cell.getY() < ceiling) {
                    cells.add(cell.immutable());
                }
            }
        }
        return cells.stream().sorted().limit(MarkerShellAssembly.MAX_HIGHLIGHTS).toList();
    }

    private static AssemblyDiagnostic bypass(ShipDesign design, List<Branch> tree, int support) {
        var byNode = new Branch[design.nodes().size()];
        tree.forEach(branch -> byNode[branch.node()] = branch);
        var faces = new LinkedHashSet<CutFace>();
        var cells = new LinkedHashSet<BlockPos>();
        for (var branch = byNode[support]; branch.link() >= 0; branch = byNode[branch.parent()]) {
            var link = design.links().get(branch.link());
            var first = design.nodes().get(link.first().node());
            if (link.cutFaces().isEmpty()) {
                cells.add(contactCell(first, link.first()));
                cells.add(contactCell(design.nodes().get(link.second().node()), link.second()));
            } else {
                var origin = first.hullOrigin();
                link.cutFaces().forEach(face -> faces.add(new CutFace(origin.offset(face.block()), face.normal())));
            }
        }
        return new AssemblyDiagnostic(Severity.ERROR, message("bypass"), List.copyOf(cells), List.copyOf(faces));
    }

    private static BlockPos contactCell(Node node, Endpoint end) {
        var normal = node.pose().rotation().rotate(end.normal());
        return BlockPos.containing(node.point(end.anchor()).relative(normal.getOpposite(), 0.001));
    }

    private static AssemblyDiagnostic empty(BlockPos base) {
        return new AssemblyDiagnostic(Severity.ERROR, message("empty"), List.of(base), List.of(new CutFace(base, Direction.UP)));
    }

    private static AssemblyDiagnostic error(String key, BlockPos base, Object... args) {
        return new AssemblyDiagnostic(Severity.ERROR, message(key, args), List.of(base), List.of());
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram.hull_envelope_" + key, args);
    }

    private static double deckRadius(Node support, BlockPos base, Vec3 axis) {
        var top = new ArrayList<Cell>();
        var below = new ArrayList<Cell>();
        var origin = support.hullOrigin();
        support.hull().forEachBlock((pos, state) -> {
            var cell = origin.offset(pos);
            if (cell.getY() == base.getY()) {
                top.add(new Cell(cell.getX(), cell.getZ()));
            } else if (cell.getY() == base.getY() - 1) {
                below.add(new Cell(cell.getX(), cell.getZ()));
            }
        });
        // A base attached from the side can still use its own layer as the deck.
        boolean underneath = below.contains(new Cell(base.getX(), base.getZ()));
        return HullLayerRadius.fit(underneath ? below : top, axis.x, axis.z, base.getY() - (underneath ? 1 : 0),
                SmoothTankHulls.nodeShells(support));
    }

    private static PayloadExtent extent(AABB box, Vec3 axis) {
        return new PayloadExtent(box.minY - axis.y, box.maxY - axis.y,
                box.minX - axis.x, box.minZ - axis.z, box.maxX - axis.x, box.maxZ - axis.z);
    }

    static boolean isLobe(Node node) {
        return node.shell() != null && node.shell().kind() == Kind.FAIRING;
    }

    static boolean isBase(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof FairingBaseBlock;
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
                groups.add(new HullFairings.Group(members, links, support.node(), axis, parent.point(support.anchor())));
            }
        });
        return groups;
    }

    record Input(double radius, List<PayloadExtent> cargo, ShellMaterial material,
                 NoseConeBlock.Style style, NoseConeStyles.Values values) {}
    record Result(ShipDesign design, List<AssemblyDiagnostic> diagnostics, Map<BlockPos, WorldFit> world) {}
    private record Joint(int link, int support, int payload) {}
}
