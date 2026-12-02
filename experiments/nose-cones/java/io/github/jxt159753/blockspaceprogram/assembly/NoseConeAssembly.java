package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Fit;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Issue;
import io.github.jxt159753.blockspaceprogram.part.NoseConeProfile;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class NoseConeAssembly {
    private static final boolean CIRCUMSCRIBED = "circumscribed".equals(System.getProperty("bsp.noseCones.diameter"));
    private static final boolean COLLISION = Boolean.parseBoolean(System.getProperty("bsp.noseCones.collision", "true"));
    public static final int MAX_HIGHLIGHTS = 16384;

    private NoseConeAssembly() {}

    static boolean collisionsEnabled() {
        return COLLISION;
    }

    public static List<Placement> fit(Map<BlockPos, BlockState> structure) {
        var markers = new LinkedHashSet<Cell>();
        structure.forEach((pos, state) -> {
            if (NoseConeBlock.isMarker(state)) {
                markers.add(new Cell(pos.getX(), pos.getY(), pos.getZ()));
            }
        });
        if (markers.isEmpty()) {
            return List.of();
        }
        var cuts = HullAssembly.noseConeCuts(structure);
        return NoseConeLayout.fit(markers, cell -> HullAssembly.noseConeSupport(structure.get(pos(cell))),
                (from, to) -> !cuts.contains(new CutFace(pos(from), direction(from, to))), CIRCUMSCRIBED)
                .entrySet().stream().map(entry -> {
                    var marker = pos(entry.getKey());
                    return new Placement(marker, entry.getValue(), NoseConeBlock.appearance(structure.get(marker)));
                }).toList();
    }

    static Result attach(ShipDesign design, Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> owners,
            int hullOffset, ServerLevel level, BlockPos origin) {
        var placements = fit(structure);
        if (placements.isEmpty()) {
            return new Result(design, List.of(), null, null);
        }
        var settings = NoseConeStyles.server();
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        var blocked = new HashSet<BlockPos>();
        Component error = null;
        Component warning = null;
        var wrapping = WorldWrapping.in(level);
        for (var placement : placements) {
            var marker = wrapping.fold(placement.marker()).toShortString();
            Integer owner = owners.get(placement.marker().below());
            if (owner == null || placement.fit().issue() == Issue.NO_SUPPORT) {
                error = message("no_support", marker);
                continue;
            }
            if (nodes.size() == ShipDesign.MAX_ASSEMBLY_NODES) {
                error = message("node_limit", ShipDesign.MAX_ASSEMBLY_NODES);
                break;
            }
            var shell = placement.shell(settings, placement.fit().diameter(), level.getHeight());
            if (shell == null) {
                error = message("size", marker);
                continue;
            }
            Vec3 axis = placement.axis().subtract(Vec3.atLowerCornerOf(origin));
            var node = Node.shell(shell, axis);
            if (warning == null && placement.fit().issue() != Issue.NONE) {
                warning = message(placement.fit().issue().name().toLowerCase(Locale.ROOT), marker);
            }
            var cells = cells(node);
            findObstructions(level, origin, wrapping, node, cells, blocked);
            var parent = new Endpoint(hullOffset + owner, -1, Direction.UP,
                    nodes.get(hullOffset + owner).pose().localPoint(axis));
            links.add(new Link(parent, new Endpoint(nodes.size(), -1, Direction.DOWN, Vec3.ZERO), true, false, -1));
            nodes.add(node);
        }
        if (!blocked.isEmpty()) {
            error = message("blocked", blocked.size());
        }
        return new Result(new ShipDesign(nodes, links, design.stageCount()),
                blocked.stream().sorted().limit(MAX_HIGHLIGHTS).toList(), error, warning);
    }

    private static void findObstructions(ServerLevel level, BlockPos origin, WorldWrapping.XAxis wrapping, Node node,
            Set<BlockPos> cells, Set<BlockPos> blocked) {
        for (var cell : cells) {
            var world = wrapping.fold(origin.offset(cell));
            if (!level.isOutsideBuildHeight(world) && (!level.hasChunkAt(world)
                    || obstructs(level.getBlockState(world)))) {
                blocked.add(cell);
            }
        }
        var reference = Vec3.atLowerCornerOf(origin);
        var bounds = node.bounds().move(reference);
        var center = bounds.getCenter();
        var query = bounds.move(wrapping.fold(center).subtract(center)).inflate(BakedPart.MAX_EXTENT);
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

    private static boolean obstructs(BlockState state) {
        return !HullAssembly.isBoundary(state) && !NoseConeBlock.isMarker(state);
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

    private static Component message(String key, Object... arguments) {
        return Component.translatable("nose_cones.blockspaceprogram." + key, arguments);
    }

    record Result(ShipDesign design, List<BlockPos> blocked, @Nullable Component error, @Nullable Component warning) {}

    public record Placement(BlockPos marker, Fit fit, NoseConeBlock.Appearance appearance) {
        public Vec3 axis() {
            return new Vec3(fit.x(), fit.y(), fit.z());
        }

        @Nullable
        public RevolvedShell shell(NoseConeStyles.Settings settings, double diameter, int maxHeight) {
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
