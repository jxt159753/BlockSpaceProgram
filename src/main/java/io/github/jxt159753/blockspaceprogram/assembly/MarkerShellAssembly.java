package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyDiagnostic.Severity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Fit;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Issue;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Match;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Mount;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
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

/** Detects both kinds of axial marker in the same block grid and attaches the fitted shell to its deck. */
public final class MarkerShellAssembly {
    public static final int MAX_HIGHLIGHTS = 16384;
    private static final String SHIELD_BLOCKED = "heat_shields.blockspaceprogram.blocked";
    private static final String BLOCKED_MESSAGE = "nose_cones.blockspaceprogram.blocked";

    private MarkerShellAssembly() {}

    public static Map<BlockPos, Match> fit(Map<BlockPos, BlockState> structure, Set<BlockPos> markers, Set<CutFace> cuts) {
        var fits = new LinkedHashMap<BlockPos, Match>();
        var noses = new HashSet<Cell>();
        var shields = new HashSet<Cell>();
        for (var marker : markers) {
            var block = (ShellMarkerBlock) structure.get(marker).getBlock();
            var support = block.outward().getOpposite();
            if (cuts.contains(new CutFace(marker, support))) {
                fits.put(marker, new Match(fallback(marker, Issue.NO_SUPPORT), Set.of(cell(marker.relative(support))), Set.of()));
            } else {
                (block instanceof HeatShieldBlock ? shields : noses).add(cell(marker));
            }
        }
        fit(structure, cuts, fits, noses, Mount.NOSE, Direction.DOWN);
        fit(structure, cuts, fits, shields, Mount.SHIELD, Direction.UP);
        return fits;
    }

    private static void fit(Map<BlockPos, BlockState> structure, Set<CutFace> cuts, Map<BlockPos, Match> fits,
            Set<Cell> targets, Mount mount, Direction support) {
        if (targets.isEmpty()) {
            return;
        }
        NoseConeLayout.match(mount, targets, cell -> {
            var pos = pos(cell);
            var state = structure.get(pos);
            return state != null && state.getBlock() instanceof ShellMarkerBlock block
                    && block.outward().getOpposite() == support && !cuts.contains(new CutFace(pos, support));
        }, cell -> HullAssembly.markerSupport(structure.get(pos(cell))),
                (from, to) -> !cuts.contains(new CutFace(pos(from), direction(from, to))))
                .forEach((marker, fit) -> fits.put(pos(marker), fit));
    }

    static Component inspect(ServerLevel level, BlockPos pos, BlockState state) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var error = HullAssembly.collect(level, pos, structure, WorldWrapping.in(level));
        var fit = error == null ? fit(structure, Set.of(pos), HullAssembly.markerCuts(structure)).get(pos).fit()
                : fallback(pos, Issue.NONE);
        var placement = new Placement(fit, state);
        var shell = placement.shell(NoseConeStyles.server(), level.getHeight());
        if (shell == null) {
            return message("inspection_size", pos.toShortString());
        }
        var status = message("inspection", NoseConeBlock.appearance(state).style().label(),
                decimal(fit.diameter(), 2), decimal(shell.profile().height(), 2),
                decimal(shell.mass(), 2), decimal(shell.dragCoefficient(), 3));
        var warning = error == null && fit.issue() != Issue.NONE
                ? message("inspection_" + issueKey(fit.issue()), pos.toShortString()) : error;
        return warning == null ? status : status.copy().append(" ").append(warning);
    }

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> owners,
            int hullOffset, BlockPos origin, int maxHeight, Obstructions obstructions) {
        var markers = structure.keySet().stream().filter(pos -> ShellMarkerBlock.isMarker(structure.get(pos)))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (markers.isEmpty()) {
            return new Result(design, List.of());
        }
        var fits = fit(structure, markers, HullAssembly.markerCuts(structure));
        var settings = NoseConeStyles.server();
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var errors = new ArrayList<AssemblyDiagnostic>();
        var warnings = new ArrayList<AssemblyDiagnostic>();
        var duplicates = new HashSet<BlockPos>();
        int maxBlocks = ShipServerConfig.SPEC.isLoaded() ? ShipServerConfig.MAX_HULL_BLOCKS.get()
                : ShipServerConfig.DEFAULT_MAX_HULL_BLOCKS;
        for (var pos : markers) {
            if (duplicates.contains(pos)) {
                continue;
            }
            var match = fits.get(pos);
            var placement = new Placement(match.fit(), structure.get(pos));
            var marker = pos.subtract(origin);
            var support = placement.support();
            Integer owner = owners.get(pos.relative(support));
            AssemblyDiagnostic diagnostic;
            if (owner == null || placement.fit().issue() == Issue.NO_SUPPORT) {
                diagnostic = new AssemblyDiagnostic(Severity.ERROR, placement.error("no_support"), List.of(marker),
                        List.of(new CutFace(marker, support)));
            } else if (placement.isShield() && match.fit().issue() == Issue.MULTIPLE) {
                var group = match.layer().stream().map(MarkerShellAssembly::pos).map(BlockPos::below)
                        .filter(candidate -> markers.contains(candidate) && structure.get(candidate).getBlock() instanceof HeatShieldBlock
                                && fits.get(candidate).fit().issue() == Issue.MULTIPLE)
                        .sorted().toList();
                duplicates.addAll(group);
                diagnostic = new AssemblyDiagnostic(Severity.ERROR, placement.error("multiple"),
                        group.stream().limit(MAX_HIGHLIGHTS).map(cell -> cell.subtract(origin)).toList(), List.of());
            } else if (placement.isShield() && !HeatShieldProfile.fits(match.fit().diameter(), maxBlocks)) {
                diagnostic = new AssemblyDiagnostic(Severity.ERROR,
                        placement.error("footprint", decimal(match.fit().diameter(), 2), maxBlocks), List.of(marker), List.of());
            } else if (nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
                diagnostic = AssemblyDiagnostic.error(placement.error("node_limit", ShipDesign.MAX_ASSEMBLY_NODES));
            } else {
                var shell = placement.shell(settings, maxHeight);
                if (shell == null) {
                    diagnostic = new AssemblyDiagnostic(Severity.ERROR, placement.error("size"), List.of(marker), List.of());
                } else {
                    var node = Node.shell(shell, placement.axis().subtract(Vec3.atLowerCornerOf(origin)));
                    var blocked = new HashSet<BlockPos>();
                    obstructions.find(pos, node, cells(node), blocked);
                    appendShell(nodes, links, hullOffset + owner, node);
                    diagnostic = blocked.isEmpty() ? null : blockedDiagnostic(node, blocked);
                    if (!placement.isShield() && warnings.size() < AssemblyDiagnostic.MAX_ENTRIES) {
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
        var previewed = design.nodes().stream().filter(MarkerShellAssembly::hasCells)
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
                if (!ShellMarkerBlock.isMarker(state) || nodes.size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
                    return;
                }
                var marker = origin.offset(local);
                var fit = fallback(marker, Issue.NO_SUPPORT);
                var placement = new Placement(fit, state);
                if (HullAssembly.markerSupport(blocks.get(marker.relative(placement.support()))) || previewed.contains(placement.axis())) {
                    return;
                }
                var shell = placement.shell(settings, DimensionType.Y_SIZE);
                if (shell != null) {
                    appendShell(nodes, links, owner, Node.shell(shell, placement.axis()));
                }
            });
        }
        return nodes.size() == design.nodes().size() ? design
                : new ShipDesign(nodes, links, design.stageCount(), design.sourceNodes());
    }

    private static void appendShell(List<Node> nodes, List<Link> links, int owner, Node shell) {
        boolean shield = isShield(shell);
        var outward = shield ? Direction.DOWN : Direction.UP;
        var anchor = shield ? new Vec3(0, 1, 0) : Vec3.ZERO;
        var parent = new Endpoint(owner, -1, outward, nodes.get(owner).pose().localPoint(shell.point(anchor)));
        links.add(new Link(parent, new Endpoint(nodes.size(), -1, outward.getOpposite(), anchor), true, false, -1));
        nodes.add(shell);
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

    static boolean isShield(Node node) {
        return node.shell() != null && node.shell().kind() == Kind.HEAT_SHIELD;
    }

    static boolean hasCells(Node node) {
        return isNose(node) || isShield(node);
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
        var shells = existing.stream().filter(MarkerShellAssembly::hasCells).toList();
        if (shells.isEmpty()) {
            return null;
        }
        var occupied = new HashSet<BlockPos>();
        for (var part : incoming) {
            // A collider can reach half a block beyond the shell's surface because the rule uses cell centers.
            var bounds = part.bounds().inflate(0.5);
            if (shells.stream().anyMatch(shell -> shell.bounds().intersects(bounds))) {
                occupied.addAll(ShipCollisionLayout.rasterize(part.part(), part.pose().origin(), part.pose().rotation()).keySet());
            }
        }
        var blocked = new HashSet<BlockPos>();
        Node first = null;
        for (var shell : shells) {
            if (first == null || first.shell().kind() == shell.shell().kind()) {
                blocked.addAll(cells(shell, occupied));
                if (first == null && !blocked.isEmpty()) {
                    first = shell;
                }
            }
        }
        return first == null ? null : blockedDiagnostic(first, blocked);
    }

    static List<AssemblyDiagnostic> obstructionDiagnostics(ShipDesign design) {
        var shells = design.nodes().stream().filter(MarkerShellAssembly::hasCells).toList();
        if (shells.isEmpty()) {
            return List.of();
        }
        var grid = new AssemblyHullEditor.Grid(design);
        var blocks = grid.blocks();
        var parts = grid.partCollisionCells();
        var occupied = new HashSet<>(blocks.keySet());
        occupied.addAll(parts);

        var diagnostics = new ArrayList<AssemblyDiagnostic>();
        for (var shell : shells) {
            var blocked = cells(shell, occupied);
            var marker = marker(shell, blocks);
            if (marker != null && !parts.contains(marker)) {
                blocked.remove(marker);
            }
            if (!blocked.isEmpty()) {
                diagnostics.add(blockedDiagnostic(shell, blocked));
            }
        }
        return diagnostics;
    }

    private static @Nullable BlockPos marker(Node shell, Map<BlockPos, BlockState> blocks) {
        var position = shell.pose().position();
        var appearance = shell.shell().nose().orElse(null);
        // A full-width even deck has a single marker among the four blocks meeting at the saved axis.
        for (var cell : BlockPos.betweenClosed(BlockPos.containing(position.add(-0.5, 0, -0.5)), BlockPos.containing(position))) {
            var state = blocks.get(cell);
            if (NoseConeLayout.centered(cell.getX(), cell.getZ(), position.x(), position.z())
                    && ShellMarkerBlock.isMarker(state) && (isShield(shell) ? state.getBlock() instanceof HeatShieldBlock
                            : state.getBlock() instanceof NoseConeBlock && NoseConeBlock.appearance(state).equals(appearance))) {
                return cell.immutable();
            }
        }
        return null;
    }

    static boolean isObstruction(AssemblyDiagnostic diagnostic) {
        return obstructionKey(diagnostic) != null;
    }

    static @Nullable String obstructionKey(AssemblyDiagnostic diagnostic) {
        if (diagnostic.message().getContents() instanceof TranslatableContents message) {
            return switch (message.getKey()) {
                case SHIELD_BLOCKED -> "heat_shield_blocked";
                case BLOCKED_MESSAGE -> "nose_cone_blocked";
                default -> null;
            };
        }
        return null;
    }

    private static AssemblyDiagnostic blockedDiagnostic(Node shell, Set<BlockPos> blocked) {
        var key = isShield(shell) ? SHIELD_BLOCKED : BLOCKED_MESSAGE;
        return new AssemblyDiagnostic(Severity.ERROR, Component.translatable(key, blocked.size()),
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
            match.layer().stream().map(MarkerShellAssembly::pos).map(BlockPos::above).filter(markers::contains)
                    .map(pos -> pos.subtract(origin)).filter(pos -> !pos.equals(marker)).sorted()
                    .limit(MAX_HIGHLIGHTS - 1).forEach(highlighted::add);
        } else {
            match.layer().stream().map(MarkerShellAssembly::pos).map(pos -> pos.subtract(origin)).sorted()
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

    private record Placement(Fit fit, BlockState state) {
        boolean isShield() {
            return state.getBlock() instanceof HeatShieldBlock;
        }

        Direction support() {
            return ((ShellMarkerBlock) state.getBlock()).outward().getOpposite();
        }

        Component error(String key, Object... arguments) {
            return isShield() ? Component.translatable("heat_shields.blockspaceprogram." + key, arguments)
                    : message(key, arguments);
        }

        Vec3 axis() {
            return new Vec3(fit.x(), fit.y(), fit.z());
        }

        @Nullable
        RevolvedShell shell(NoseConeStyles.Settings settings, int maxHeight) {
            double diameter = fit.diameter();
            if (isShield()) {
                var shell = RevolvedShell.create(Kind.HEAT_SHIELD, HeatShieldProfile.create(diameter),
                        ShellMaterial.get(Kind.HEAT_SHIELD));
                return Double.isFinite(shell.mass()) ? shell : null;
            }
            var appearance = NoseConeBlock.appearance(state);
            var values = settings.values(appearance.style());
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
