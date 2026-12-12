package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Severity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Fit;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Issue;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Match;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class NoseConeAssembly {
    public static final int MAX_HIGHLIGHTS = 16384;
    private static final String BLOCKED_MESSAGE = "nose_cones.blockspaceprogram.blocked";

    private NoseConeAssembly() {}

    public static Map<BlockPos, Match> fit(Map<BlockPos, BlockState> structure, Set<BlockPos> markers, Set<CutFace> cuts) {
        var fits = new LinkedHashMap<BlockPos, Match>();
        var targets = new HashSet<Cell>();
        for (var marker : markers) {
            if (cuts.contains(new CutFace(marker, Direction.DOWN))) {
                fits.put(marker, new Match(fallback(marker, Issue.NO_SUPPORT), Set.of(cell(marker.below())), Set.of()));
            } else {
                targets.add(cell(marker));
            }
        }
        NoseConeLayout.match(targets, cell -> NoseConeBlock.isMarker(structure.get(pos(cell)))
                        && !cuts.contains(new CutFace(pos(cell), Direction.DOWN)),
                cell -> HullAssembly.noseConeSupport(structure.get(pos(cell))),
                (from, to) -> !cuts.contains(new CutFace(pos(from), direction(from, to))))
                .forEach((marker, fit) -> fits.put(pos(marker), fit));
        return fits;
    }

    static Component inspect(ServerLevel level, BlockPos pos, BlockState state) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var error = HullAssembly.collect(level, pos, structure, WorldWrapping.in(level));
        var fit = error == null ? fit(structure, Set.of(pos), HullAssembly.noseConeCuts(structure)).get(pos).fit()
                : fallback(pos, Issue.NONE);
        var placement = new Placement(fit, NoseConeBlock.appearance(state));
        var shell = placement.shell(NoseConeStyles.server(), level.getHeight());
        if (shell == null) {
            return message("inspection_size", pos.toShortString());
        }
        var status = message("inspection", placement.appearance().style().label(),
                decimal(fit.diameter(), 2), decimal(shell.profile().height(), 2),
                decimal(shell.mass(), 2), decimal(shell.dragCoefficient(), 3));
        var warning = error == null && fit.issue() != Issue.NONE
                ? message("inspection_" + issueKey(fit.issue()), pos.toShortString()) : error;
        return warning == null ? status : status.copy().append(" ").append(warning);
    }

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> owners,
            int hullOffset, BlockPos origin, int maxHeight, Obstructions obstructions) {
        var markers = structure.keySet().stream().filter(pos -> NoseConeBlock.isMarker(structure.get(pos)))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (markers.isEmpty()) {
            return new Result(design, List.of());
        }
        var fits = fit(structure, markers, HullAssembly.noseConeCuts(structure));
        var settings = NoseConeStyles.server();
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var errors = new ArrayList<AssemblyDiagnostic>();
        var warnings = new ArrayList<AssemblyDiagnostic>();
        for (var pos : markers) {
            var match = fits.get(pos);
            var placement = new Placement(match.fit(), NoseConeBlock.appearance(structure.get(pos)));
            var marker = pos.subtract(origin);
            Integer owner = owners.get(pos.below());
            AssemblyDiagnostic diagnostic;
            if (owner == null || placement.fit().issue() == Issue.NO_SUPPORT) {
                diagnostic = new AssemblyDiagnostic(Severity.ERROR, message("no_support"), List.of(marker),
                        List.of(new CutFace(marker, Direction.DOWN)));
            } else if (nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
                diagnostic = AssemblyDiagnostic.error(message("node_limit", ShipDesign.MAX_ASSEMBLY_NODES));
            } else {
                var shell = placement.shell(settings, maxHeight);
                if (shell == null) {
                    diagnostic = new AssemblyDiagnostic(Severity.ERROR, message("size"), List.of(marker), List.of());
                } else {
                    var node = Node.shell(shell, placement.axis().subtract(Vec3.atLowerCornerOf(origin)));
                    var blocked = new HashSet<BlockPos>();
                    obstructions.find(pos, node, cells(node), blocked);
                    appendNose(nodes, links, hullOffset + owner, node);
                    diagnostic = blocked.isEmpty() ? null : blockedDiagnostic(blocked);
                    if (warnings.size() < AssemblyDiagnostic.MAX_ENTRIES) {
                        var warning = warning(match, marker, origin, markers);
                        if (warning != null) {
                            warnings.add(warning);
                        }
                    }
                }
            }
            if (diagnostic != null && errors.size() < AssemblyDiagnostic.MAX_ENTRIES) {
                errors.add(diagnostic);
            }
        }
        errors.addAll(warnings);
        return new Result(new ShipDesign(nodes, links, design.stageCount()), errors);
    }

    /** Keeps unsupported markers visible in an invalid assembly table draft. */
    static ShipDesign withUnsupportedPreviews(ShipDesign design, Map<BlockPos, BlockState> blocks) {
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var previewed = design.nodes().stream().filter(NoseConeAssembly::isNose)
                .map(node -> node.pose().position()).collect(Collectors.toSet());
        var settings = NoseConeStyles.server();
        for (int index = 0; index < design.nodes().size() && nodes.size() < ShipDesign.MAX_ASSEMBLY_NODES; index++) {
            var hull = design.nodes().get(index);
            if (hull.hull() == null) {
                continue;
            }
            int owner = index;
            var origin = hull.hullOrigin();
            hull.hull().forEachBlock((local, state) -> {
                if (!NoseConeBlock.isMarker(state) || nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
                    return;
                }
                var marker = origin.offset(local);
                var fit = fallback(marker, Issue.NO_SUPPORT);
                var placement = new Placement(fit, NoseConeBlock.appearance(state));
                if (HullAssembly.noseConeSupport(blocks.get(marker.below())) || previewed.contains(placement.axis())) {
                    return;
                }
                var shell = placement.shell(settings, DimensionType.Y_SIZE);
                if (shell != null) {
                    appendNose(nodes, links, owner, Node.shell(shell, placement.axis()));
                }
            });
        }
        return nodes.size() == design.nodes().size() ? design
                : new ShipDesign(nodes, links, design.stageCount(), design.sourceNodes());
    }

    private static void appendNose(List<Node> nodes, List<Link> links, int owner, Node nose) {
        var parent = new Endpoint(owner, -1, Direction.UP, nodes.get(owner).pose().localPoint(nose.pose().position()));
        links.add(new Link(parent, new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, false, -1));
        nodes.add(nose);
    }

    static void findWorldObstructions(ServerLevel level, BlockPos origin, WorldWrapping.XAxis wrapping,
            BlockPos marker, Node node, Set<BlockPos> cells, Set<BlockPos> blocked) {
        if (cells.isEmpty()) {
            return;
        }
        for (var cell : cells) {
            var world = wrapping.fold(origin.offset(cell));
            if (!world.equals(wrapping.fold(marker)) && (!level.isInWorldBounds(world) || !level.hasChunkAt(world)
                    || !HullAssembly.isBoundary(level.getBlockState(world)))) {
                blocked.add(cell);
            }
        }
        var reference = Vec3.atLowerCornerOf(origin);
        // Parts can overlap the edge of a rasterized cell outside the continuous surface.
        var bounds = node.bounds().move(reference).inflate(0.5);
        for (var part : WorldPartPlacement.nearbyParts(level, bounds, wrapping)) {
            if (!wrapping.nearestCopy(reference, part.getBoundingBox()).intersects(bounds)) {
                continue;
            }
            var quarters = PartPose.snap(wrapping.delta(reference, part.position()));
            ShipCollisionLayout.rasterize(part.part(), quarters, part.rotation()).keySet().stream()
                    .filter(cells::contains).forEach(blocked::add);
        }
    }

    public static boolean isNose(Node node) {
        return node.shell() != null && node.shell().kind() == Kind.NOSE_CONE;
    }

    static Set<BlockPos> cells(Node node) {
        return ShipCollisionLayout.revolvedCells(node.shell().geometry(), node.pose().position(),
                node.pose().rotation().rotate(Direction.UP), node.bounds());
    }

    private static Set<BlockPos> cells(Node node, Iterable<BlockPos> candidates) {
        return ShipCollisionLayout.revolvedCells(node.shell().geometry(), node.pose().position(),
                node.pose().rotation().rotate(Direction.UP), candidates);
    }

    static @Nullable AssemblyDiagnostic placementObstruction(List<Node> existing, List<Node> incoming) {
        var noses = existing.stream().filter(NoseConeAssembly::isNose).toList();
        if (noses.isEmpty()) {
            return null;
        }
        var occupied = new HashSet<BlockPos>();
        for (var part : incoming) {
            // A collider can reach half a block beyond the cone's surface because the rule uses cell centers.
            var bounds = part.bounds().inflate(0.5);
            if (noses.stream().anyMatch(nose -> nose.bounds().intersects(bounds))) {
                occupied.addAll(ShipCollisionLayout.rasterize(part.part(), part.pose().origin(), part.pose().rotation()).keySet());
            }
        }
        var blocked = new HashSet<BlockPos>();
        for (var nose : noses) {
            blocked.addAll(cells(nose, occupied));
        }
        return blocked.isEmpty() ? null : blockedDiagnostic(blocked);
    }

    static List<AssemblyDiagnostic> obstructionDiagnostics(ShipDesign design) {
        var noses = design.nodes().stream().filter(NoseConeAssembly::isNose).toList();
        if (noses.isEmpty()) {
            return List.of();
        }
        var grid = new AssemblyHullEditor.Grid(design);
        var blocks = grid.blocks();
        var parts = grid.partCollisionCells();
        var occupied = new HashSet<>(blocks.keySet());
        occupied.addAll(parts);

        var diagnostics = new ArrayList<AssemblyDiagnostic>();
        for (var nose : noses) {
            var blocked = cells(nose, occupied);
            var marker = marker(nose, blocks);
            if (marker != null && !parts.contains(marker)) {
                blocked.remove(marker);
            }
            if (!blocked.isEmpty()) {
                diagnostics.add(blockedDiagnostic(blocked));
            }
        }
        return diagnostics;
    }

    private static @Nullable BlockPos marker(Node nose, Map<BlockPos, BlockState> blocks) {
        var position = nose.pose().position();
        var appearance = nose.shell().nose().orElse(null);
        // A full-width even deck has a single marker among the four blocks meeting at the saved axis.
        for (var cell : BlockPos.betweenClosed(BlockPos.containing(position.add(-0.5, 0, -0.5)), BlockPos.containing(position))) {
            var state = blocks.get(cell);
            if (NoseConeLayout.centered(cell.getX(), cell.getZ(), position.x(), position.z())
                    && NoseConeBlock.isMarker(state) && NoseConeBlock.appearance(state).equals(appearance)) {
                return cell.immutable();
            }
        }
        return null;
    }

    static boolean isObstruction(AssemblyDiagnostic diagnostic) {
        return diagnostic.message().getContents() instanceof TranslatableContents message
                && message.getKey().equals(BLOCKED_MESSAGE);
    }

    private static AssemblyDiagnostic blockedDiagnostic(Set<BlockPos> blocked) {
        return new AssemblyDiagnostic(Severity.ERROR, Component.translatable(BLOCKED_MESSAGE, blocked.size()),
                blocked.stream().sorted().limit(MAX_HIGHLIGHTS).toList(), List.of());
    }

    private static Direction direction(Cell from, Cell to) {
        return to.x() > from.x() ? Direction.EAST : to.x() < from.x() ? Direction.WEST
                : to.z() > from.z() ? Direction.SOUTH : Direction.NORTH;
    }

    private static BlockPos pos(Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    private static Cell cell(BlockPos pos) {
        return new Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    public static Fit fallback(BlockPos pos, Issue issue) {
        return NoseConeLayout.fallback(cell(pos), issue);
    }

    private static @Nullable AssemblyDiagnostic warning(Match match, BlockPos marker, BlockPos origin, Set<BlockPos> markers) {
        var issue = match.fit().issue();
        if (issue == Issue.NONE) {
            return null;
        }
        var highlighted = new ArrayList<BlockPos>();
        highlighted.add(marker);
        if (issue == Issue.MULTIPLE) {
            match.layer().stream().map(NoseConeAssembly::pos).map(BlockPos::above).filter(markers::contains)
                    .map(pos -> pos.subtract(origin)).filter(pos -> !pos.equals(marker)).sorted()
                    .limit(MAX_HIGHLIGHTS - 1).forEach(highlighted::add);
        } else {
            match.layer().stream().map(NoseConeAssembly::pos).map(pos -> pos.subtract(origin)).sorted()
                    .limit(MAX_HIGHLIGHTS - 1).forEach(highlighted::add);
        }
        return new AssemblyDiagnostic(Severity.WARNING, message(issueKey(issue)), highlighted, List.of());
    }

    private static String issueKey(Issue issue) {
        return issue.name().toLowerCase(Locale.ROOT);
    }

    private static String decimal(double value, int places) {
        return String.format(Locale.ROOT, "%." + places + "f", value);
    }

    private static Component message(String key, Object... arguments) {
        return Component.translatable("nose_cones.blockspaceprogram." + key, arguments);
    }

    @FunctionalInterface
    interface Obstructions {
        void find(BlockPos marker, Node node, Set<BlockPos> cells, Set<BlockPos> blocked);
    }

    record Result(ShipDesign design, List<AssemblyDiagnostic> diagnostics) {}

    private record Placement(Fit fit, NoseConeBlock.Appearance appearance) {
        public Vec3 axis() {
            return new Vec3(fit.x(), fit.y(), fit.z());
        }

        @Nullable
        RevolvedShell shell(NoseConeStyles.Settings settings, int maxHeight) {
            var values = settings.values(appearance.style());
            double diameter = fit.diameter();
            double height = diameter * values.lengthRatio();
            if (height > maxHeight || !(height > 0)) {
                return null;
            }
            var profile = NoseConeProfile.control(diameter, values.lengthRatio());
            double mass = appearance.style().silhouette().tessellate(profile).area(false) * settings.surfaceDensity();
            return Double.isFinite(mass) ? new RevolvedShell(Kind.NOSE_CONE, profile, mass, settings.heatResistance(),
                    values.dragCoefficient(), Optional.of(appearance)) : null;
        }
    }
}
