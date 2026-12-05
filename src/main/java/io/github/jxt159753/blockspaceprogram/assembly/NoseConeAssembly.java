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
import io.github.jxt159753.blockspaceprogram.part.Part;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class NoseConeAssembly {
    public static final int MAX_HIGHLIGHTS = 16384;

    private NoseConeAssembly() {}

    public static Map<BlockPos, Match> fit(Map<BlockPos, BlockState> structure, Set<BlockPos> markers, Set<CutFace> cuts) {
        var fits = new LinkedHashMap<BlockPos, Match>();
        var targets = markers.stream().map(NoseConeAssembly::cell).collect(Collectors.toSet());
        NoseConeLayout.match(targets, cell -> NoseConeBlock.isMarker(structure.get(pos(cell))),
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
                    if (blocked.isEmpty()) {
                        diagnostic = warnings.size() < AssemblyDiagnostic.MAX_ENTRIES ? warning(match, marker, origin, markers) : null;
                    } else {
                        diagnostic = new AssemblyDiagnostic(Severity.ERROR, message("blocked", blocked.size()),
                                blocked.stream().sorted().limit(MAX_HIGHLIGHTS).toList(), List.of());
                    }
                }
            }
            if (diagnostic != null) {
                var entries = diagnostic.isError() ? errors : warnings;
                if (entries.size() < AssemblyDiagnostic.MAX_ENTRIES) {
                    entries.add(diagnostic);
                }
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
        var center = bounds.getCenter();
        var query = bounds.move(wrapping.fold(center).subtract(center)).inflate(Part.MAX_EXTENT);
        var parts = new HashSet<>(level.getEntitiesOfClass(PlacedPartEntity.class, query, PlacedPartEntity::isPickable));
        if (wrapping.width() > 0) {
            double half = wrapping.width() / 2.0;
            if (query.minX < -half) {
                parts.addAll(level.getEntitiesOfClass(PlacedPartEntity.class,
                        query.move(wrapping.width(), 0, 0), PlacedPartEntity::isPickable));
            }
            if (query.maxX > half) {
                parts.addAll(level.getEntitiesOfClass(PlacedPartEntity.class,
                        query.move(-wrapping.width(), 0, 0), PlacedPartEntity::isPickable));
            }
        }
        for (var part : parts) {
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
