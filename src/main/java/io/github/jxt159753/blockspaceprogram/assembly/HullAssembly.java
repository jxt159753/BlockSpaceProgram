package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.InterstageShroudBlock;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import org.jetbrains.annotations.Nullable;

public final class HullAssembly {
    public static final TagKey<Block> HULL_BOUNDARY = BlockSpaceProgram.HULL_BOUNDARY;
    public static final TagKey<Block> HULL_INTERACTIVE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "hull_interactive"));
    private static final int BATCH_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Direction[] SIDES = Direction.values();

    private HullAssembly() {}

    static Inspection inspect(Target target) {
        return inspect(target, Map.of());
    }

    static Inspection inspect(Target target, Map<BlockPos, Axis> seams) {
        var level = target.level();
        var start = target.start();
        var click = target.click();
        var wrapping = WorldWrapping.in(level);
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        Component rejection = collect(level, start, structure, wrapping);
        if (rejection != null) {
            return new Inspection(null, rejection);
        }

        Vec3 origin = Vec3.atLowerCornerOf(start);
        AABB bounds = structure.keySet().stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        var data = WorldAssembly.get(level);
        var contacts = new LinkedHashMap<PlacedPartEntity, HullContact>();
        var groups = new LinkedHashMap<WorldAssembly.Group, List<PlacedPartEntity>>();
        // The query must include the origins of parts whose bounds reach the hull.
        var nearbyParts = level.getEntitiesOfClass(PlacedPartEntity.class, bounds.inflate(Part.MAX_EXTENT),
                PlacedPartEntity::isPickable);
        nearbyParts.sort(Comparator.comparing(PlacedPartEntity::getUUID));
        boolean hasFairing = structure.values().stream().anyMatch(HullFairings::isPanel);
        for (var part : nearbyParts) {
            AABB box = wrapping.nearestCopy(origin, part.getBoundingBox());
            if (sharesCell(box, structure)) {
                return Inspection.rejected("hull_collision");
            }
            var group = data.group(part);
            int member = group.indexOf(part.getUUID());
            var contact = contact(level, box, structure, start, Node.placed(part.part(), pose(part, origin, wrapping)),
                    group.links(), member, hasFairing);
            if (contact != null) {
                contacts.put(part, contact);
                groups.putIfAbsent(group, new ArrayList<>());
            }
        }
        int partCount = 0;
        for (var group : groups.entrySet()) {
            partCount += group.getKey().members().size();
            if (partCount > ShipDesign.MAX_PARTS) {
                return Inspection.rejected("part_limit");
            }
            for (var member : group.getKey().members()) {
                if (!(level.getEntity(member.id()) instanceof PlacedPartEntity part) || !part.isPickable()) {
                    return Inspection.rejected("world_group");
                }
                if (sharesCell(wrapping.nearestCopy(origin, part.getBoundingBox()), structure)) {
                    return Inspection.rejected("hull_collision");
                }
                group.getValue().add(part);
            }
        }
        var parts = groups.values().stream().flatMap(List::stream).toList();
        var attached = worldParts(parts, contacts, groups, origin, wrapping);
        var layout = build(structure, start, click, attached, seams, level.getHeight(), ShipDesign.MAX_HULL_NODES, true, true,
                wrapping::fold, (marker, shell, cells, blocked) ->
                        NoseConeAssembly.findWorldObstructions(level, start, wrapping, marker, shell, cells, blocked));
        var design = layout.design();
        if (design == null) {
            return new Inspection(null, layout.error());
        }
        if (design.flightLayoutBytes(level.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            return Inspection.rejected("hull_layout_limit");
        }
        return new Inspection(new Snapshot(design, structure, groups, parts, attached.design().nodes(),
                layout.partition().bypass(), layout.seams(), layout.interstages(), layout.noseObstructions(),
                layout.noseWarning()), layout.error());
    }

    /** Builds the same hull graph for a surveyed world and for an assembly table. */
    static Layout build(Map<BlockPos, BlockState> structure, BlockPos origin, Vec3 selection,
            AttachedParts parts, Map<BlockPos, Axis> seams, int maxHeight, int maxHullNodes, boolean requireCommand,
            boolean faceConnected, UnaryOperator<BlockPos> displayPosition, NoseConeAssembly.Obstructions obstructions) {
        var partition = split(structure, origin, seams, maxHeight, faceConnected);
        if (partition.regions().size() > maxHullNodes
                || parts.design().nodes().size() + partition.regions().size() > ShipDesign.MAX_ASSEMBLY_NODES) {
            return Layout.rejected(message("hull_node_limit", maxHullNodes));
        }
        List<HullRegion> regions;
        try {
            regions = partition.regions().stream().map(region -> HullRegion.capture(region, origin, selection)).toList();
        } catch (ModularEngines.SharedNozzle error) {
            return Layout.rejected(message("hull_shared_nozzle"));
        } catch (ModularEngines.InvalidChamberSquare error) {
            return Layout.rejected(error.message());
        } catch (IllegalStateException error) {
            return Layout.rejected(message("hull_mass"));
        }
        var envelopes = EnvelopeFairings.attach(design(regions, partition, origin, parts), structure, origin, seams);
        var noses = NoseConeAssembly.attach(envelopes.design(), structure, partition.owners(), partition.absorbedNoses(),
                parts.design().nodes().size(), origin, maxHeight, displayPosition, obstructions);
        var raw = noses.design();
        var fairings = HullFairings.groups(raw);
        var fairingProblem = fairings.stream().filter(group -> !group.valid()).findFirst().orElse(null);
        Component warning = fairingProblem == null ? null : message(fairingProblem.error(),
                displayPosition.apply(origin.offset(fairingProblem.warnings().getFirst().block())).toShortString());
        if (warning == null && envelopes.problem() != null) {
            var problem = envelopes.problem();
            var position = displayPosition.apply(origin.offset(problem.block())).toShortString();
            warning = problem.lift() > 0 ? message(problem.key(), position, problem.lift()) : message(problem.key(), position);
        }
        Component layoutRejection = warning == null ? noses.error() : warning;
        int root = closestCommandNode(raw.nodes(), selection.subtract(Vec3.atLowerCornerOf(origin)));
        if (root < 0) {
            if (requireCommand && layoutRejection == null) {
                return Layout.rejected(message("hull_root"));
            }
            var anchorRegion = partition.owners().get(BlockPos.containing(selection));
            if (!requireCommand && anchorRegion != null) {
                root = parts.design().nodes().size() + anchorRegion;
            }
        }
        var order = new ArrayList<>(IntStream.range(0, raw.nodes().size()).boxed().toList());
        if (root > 0) {
            order.remove(root);
            order.addFirst(root);
        }
        if (order.isEmpty()) {
            return Layout.rejected(layoutRejection == null ? message("hull_start") : layoutRejection);
        }
        var design = defaultStages(raw.subset(order, Set.of(), BlockPos.ZERO));
        if (design.stageCount() > ShipDesign.MAX_STAGES) {
            return Layout.rejected(message("hull_invalid_stages"));
        }
        if (!design.isValidLayout()) {
            if (layoutRejection != null) {
                return Layout.rejected(layoutRejection);
            }
            var reachable = new BitSet(order.size());
            design.tree(Set.of()).forEach(branch -> reachable.set(branch.node()));
            for (int node = reachable.nextClearBit(0); node < order.size(); node = reachable.nextClearBit(node + 1)) {
                int region = order.get(node) - parts.design().nodes().size();
                if (region >= 0 && region < partition.regions().size()) {
                    var block = partition.regions().get(region).keySet().iterator().next();
                    return Layout.rejected(message("hull_disconnected", displayPosition.apply(block).toShortString()));
                }
            }
            return Layout.rejected(message("world_group"));
        }
        var appliedSeams = new HashMap<BlockPos, Axis>();
        for (var fairing : fairings) {
            if (fairing.axis() != null) {
                var id = fairing.id(raw);
                Axis alternate = HullFairings.ejectionAxis(fairing.axis(), null);
                if (seams.get(id) == alternate) {
                    appliedSeams.put(id, alternate);
                }
            }
        }
        return new Layout(design, partition, Interstage.find(design, structure, origin), noses.blocked(),
                noses.warning(), layoutRejection, Map.copyOf(appliedSeams));
    }

    record HullContact(BlockPos block, Vec3 point, Direction normal, int marker) {}

    record AttachedParts(ShipDesign design, Map<Integer, HullContact> contacts) {
        static final AttachedParts EMPTY = new AttachedParts(ShipDesign.EMPTY, Map.of());
    }

    record Layout(@Nullable ShipDesign design, @Nullable Partition partition, List<Interstage.Option> interstages,
                  List<BlockPos> noseObstructions, @Nullable Component noseWarning, @Nullable Component error,
                  Map<BlockPos, Axis> seams) {
        static Layout rejected(Component error) {
            return new Layout(null, null, List.of(), List.of(), null, error, Map.of());
        }

        Interstage.Preview withInterstages(ShipDesign staged, Set<BlockPos> disabled) {
            return Interstage.preview(staged, interstages, disabled);
        }
    }

    @Nullable
    static Component assemble(ServerPlayer player, Target target, Snapshot snapshot, ShipDesign design) {
        var level = target.level();
        var wrapping = WorldWrapping.in(level);
        Vec3 origin = Vec3.atLowerCornerOf(target.start());
        Component rejection = ShipFacilityLimits.checkLaunch(player, design);
        if (rejection != null) {
            return rejection;
        }
        if (design.flightLayoutBytes(level.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            return message("hull_layout_limit");
        }
        Set<PlacedPartEntity> replaced = Set.copyOf(snapshot.parts());
        for (var part : snapshot.parts()) {
            AABB box = part.getBoundingBox();
            if (!WorldPartPlacement.mayBuildIn(player, box)) {
                return message("world_permission");
            }
            String error = WorldPartPlacement.obstruction(level, box, replaced);
            if (error != null) {
                return message(error);
            }
        }
        for (var block : snapshot.blocks().entrySet()) {
            if (!canRemoveBlock(level, player, block.getKey(), block.getValue())) {
                return message("world_permission");
            }
        }

        var stack = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        stack.set(BlockSpaceProgram.FLIGHT_LAYOUT, design);
        var ship = AssembledShipEntity.spawn(level, stack, origin, OctahedralGroup.IDENTITY, player.getUUID());
        if (ship == null) {
            return message("world_spawn");
        }
        // Entity join handlers run before the original blocks or parts are consumed.
        var data = WorldAssembly.get(level);
        for (var group : snapshot.groups().entrySet()) {
            for (int i = 0; i < group.getValue().size(); i++) {
                var part = group.getValue().get(i);
                var member = group.getKey().members().get(i);
                if (!part.isPickable() || !data.group(part).equals(group.getKey())
                        || !member.node(part, pose(part, origin, wrapping))
                                .equals(snapshot.partNodes().get(snapshot.parts().indexOf(part)))) {
                    ship.discard();
                    return message("world_group");
                }
            }
        }
        if (!removeStructure(level, snapshot.blocks())) {
            ship.discard();
            return message("hull_changed");
        }
        data.consume(level, snapshot.groups().keySet(), snapshot.parts());
        ship.activeFlight().initializeLandingLegs();
        player.displayClientMessage(snapshot.bypass() == null ? message("world_assembled")
                : message("hull_bypassed", wrapping.fold(snapshot.bypass()).toShortString()), true);
        return null;
    }

    @Nullable
    static Component collect(Level level, BlockPos start, Map<BlockPos, BlockState> structure,
            WorldWrapping.XAxis wrapping) {
        if (!level.hasChunkAt(start) || !level.getWorldBorder().isWithinBounds(start)) {
            return message("world_bounds");
        }
        var first = level.getBlockState(start);
        if (isBoundary(first)) {
            return message("hull_start");
        }
        if (!HullBlock.canCapture(level, start, first)) {
            return unsupported(first);
        }
        int limit = ShipServerConfig.MAX_HULL_BLOCKS.get();
        var seen = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        pending.add(start);
        seen.add(wrapping.fold(start));
        structure.put(start, first);
        BlockState unsupported = null;
        while (!pending.isEmpty()) {
            BlockPos pos = pending.remove();
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (!level.isInWorldBounds(next) || !seen.add(wrapping.fold(next))) {
                    continue;
                }
                if (!level.hasChunkAt(next) || !level.getWorldBorder().isWithinBounds(next)) {
                    return message("world_bounds");
                }
                var state = level.getBlockState(next);
                if (isBoundary(state)) {
                    continue;
                }
                if (!HullBlock.canCapture(level, next, state)) {
                    if (unsupported == null) {
                        unsupported = state;
                    }
                    continue;
                }
                // Keep the geometry in the continuous frame around the selected block.
                structure.put(next, state);
                if (structure.size() > limit) {
                    return message("hull_too_large", limit);
                }
                pending.add(next);
            }
        }
        return unsupported == null ? null : unsupported(unsupported);
    }

    static boolean isBoundary(BlockState state) {
        return state.isAir() || state.is(HULL_BOUNDARY) || state.canBeReplaced() || state.liquid();
    }

    private static boolean sharesCell(AABB box, Map<BlockPos, BlockState> structure) {
        for (BlockPos pos : WorldPartPlacement.coveredBlocks(box)) {
            if (structure.containsKey(pos)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static HullContact contact(ServerLevel level, AABB box, Map<BlockPos, BlockState> structure, BlockPos origin,
            Node part, List<Link> groupLinks, int member, boolean hasFairing) {
        HullContact rigid = null;
        HullContact separable = null;
        for (BlockPos cell : WorldPartPlacement.coveredBlocks(box)) {
            for (Direction normal : Direction.values()) {
                BlockPos block = cell.relative(normal.getOpposite());
                var state = structure.get(block);
                if (state == null || !Block.isFaceFull(state.getCollisionShape(level, block), normal)) {
                    continue;
                }
                BlockPos local = block.subtract(origin);
                boolean panel = HullFairings.isPanel(state);
                if (panel || separable == null) {
                    for (int marker = 0; marker < part.part().connectors().size(); marker++) {
                        int index = marker;
                        Vec3 face = ShipPlacement.hullSeparatorContact(part, marker, local, normal);
                        if (face != null && groupLinks.stream().noneMatch(link -> link.uses(member, index))) {
                            separable = new HullContact(block, face, normal, marker);
                            if (panel || !hasFairing) {
                                return separable;
                            }
                            break;
                        }
                    }
                }
                if ((panel || rigid == null) && ShipPlacement.fitsHullFace(part, local, normal)) {
                    rigid = new HullContact(block, Vec3.atCenterOf(local).relative(normal, 0.5), normal, -1);
                    if (panel) {
                        return rigid;
                    }
                }
            }
        }
        return separable == null ? rigid : separable;
    }

    private static AttachedParts worldParts(List<PlacedPartEntity> parts, Map<PlacedPartEntity, HullContact> contacts,
            Map<WorldAssembly.Group, List<PlacedPartEntity>> groups, Vec3 origin, WorldWrapping.XAxis wrapping) {
        // The hull uses the world's whole-block grid. The root pod can sit on the quarter-block grid.
        var nodes = new ArrayList<Node>(java.util.Collections.nCopies(parts.size(), null));
        var links = new ArrayList<Link>();
        int stages = 1;
        for (var group : groups.entrySet()) {
            var members = group.getValue();
            int[] indices = new int[members.size()];
            for (int i = 0; i < members.size(); i++) {
                var part = members.get(i);
                int index = parts.indexOf(part);
                indices[i] = index;
                nodes.set(index, group.getKey().members().get(i).node(part, pose(part, origin, wrapping)));
            }
            links.addAll(ShipDesign.remapLinks(group.getKey().links(), indices, Set.of()));
            stages = Math.max(stages, group.getKey().stageCount());
        }
        var attachments = new LinkedHashMap<Integer, HullContact>();
        contacts.forEach((part, contact) -> attachments.put(parts.indexOf(part), contact));
        return new AttachedParts(new ShipDesign(nodes, links, stages), attachments);
    }

    private static ShipDesign design(List<HullRegion> regions, Partition partition, BlockPos start, AttachedParts parts) {
        var nodes = new ArrayList<>(parts.design().nodes());
        var links = new ArrayList<>(parts.design().links());
        int hullOffset = nodes.size();
        for (int index = 0; index < regions.size(); index++) {
            nodes.add(Node.hull(regions.get(index), BlockPos.ZERO)
                    .withFairingSlices(partition.fairingSlices().getOrDefault(index, List.of())));
        }
        partition.cuts().forEach((pair, faces) -> {
            var local = faces.stream().map(face -> new CutFace(face.block().subtract(start), face.normal())).toList();
            var anchor = local.getFirst();
            var first = new Endpoint(hullOffset + pair.first(), -1, anchor.normal(), anchor.center());
            var second = new Endpoint(hullOffset + pair.second(), -1, anchor.normal().getOpposite(), anchor.center());
            links.add(new Link(first, second, true, true, 0, local));
        });
        for (var contact : parts.contacts().entrySet()) {
            int index = contact.getKey();
            var node = nodes.get(index);
            var face = contact.getValue();
            Direction normal = face.normal();
            Vec3 anchor = face.point();
            var hull = new Endpoint(hullOffset + partition.owners().get(face.block()), -1, normal, anchor);
            var attached = new Endpoint(index, face.marker(), node.pose().localDirection(normal.getOpposite()),
                    node.pose().localPoint(anchor));
            boolean separable = face.marker() >= 0;
            links.add(new Link(hull, attached, true, separable, separable ? 0 : -1));
        }
        return new ShipDesign(nodes, links, parts.design().stageCount());
    }

    private static PartPose pose(PlacedPartEntity part, Vec3 origin, WorldWrapping.XAxis wrapping) {
        return new PartPose(PartPose.snap(wrapping.delta(origin, part.position())), part.rotation());
    }

    static Partition split(Map<BlockPos, BlockState> structure) {
        return split(structure, BlockPos.ZERO, Map.of());
    }

    static List<Map<BlockPos, BlockState>> smoothTankRegions(Map<BlockPos, BlockState> structure) {
        // In a connected hull, only a cut, shroud or fairing can create a second node.
        for (var state : structure.values()) {
            if (!structural(state) || separationNormal(state) != null) {
                return split(structure).regions();
            }
        }
        return List.of(structure);
    }

    static Partition split(Map<BlockPos, BlockState> structure, BlockPos origin, Map<BlockPos, Axis> seams) {
        return split(structure, origin, seams, DimensionType.Y_SIZE, false);
    }

    private static Partition split(Map<BlockPos, BlockState> structure, BlockPos origin, Map<BlockPos, Axis> seams,
            int maxNoseHeight, boolean faceConnected) {
        boolean rigidHull = structure.values().stream().distinct().allMatch(state -> structural(state) && separationNormal(state) == null);
        if (rigidHull && faceConnected && !structure.isEmpty()) {
            var owners = HashMap.<BlockPos, Integer>newHashMap(structure.size());
            structure.keySet().forEach(pos -> owners.put(pos, 0));
            return new Partition(List.of(structure), owners, Map.of(), null);
        }
        var fairings = rigidHull ? List.<HullFairings.PanelGroup>of() : HullFairings.panelGroups(structure);
        var fairingNoses = new HashSet<BlockPos>();
        fairings.forEach(group -> fairingNoses.addAll(group.attachments().keySet()));
        var hull = structure;
        if (!fairingNoses.isEmpty()) {
            // Nose markers carried by a lobe must not create an extra hull support or cut.
            hull = new LinkedHashMap<>(structure);
            hull.keySet().removeAll(fairingNoses);
        }
        var cells = indexCells(hull);
        var faces = rigidHull ? List.<PlaneFace>of() : planeFaces(hull, cells);
        var regions = new ArrayList<Map<BlockPos, BlockState>>();
        var owners = HashMap.<BlockPos, Integer>newHashMap(structure.size());
        var pending = new ArrayDeque<Cell>();
        for (BlockPos pos : hull.keySet()) {
            var start = cells.get(pos.asLong());
            if (start.owner >= 0 || !rigidHull && HullFairings.isPanel(start.state)) {
                continue;
            }
            int index = regions.size();
            var region = new HashMap<BlockPos, BlockState>();
            start.owner = index;
            pending.add(start);
            while (!pending.isEmpty()) {
                var cell = pending.remove();
                region.put(cell.pos, cell.state);
                owners.put(cell.pos, index);
                Direction support = rigidHull ? null : InterstageShroudBlock.supportFace(cell.state);
                for (Direction direction : SIDES) {
                    if ((cell.cutSides & sideBit(direction)) != 0) {
                        continue;
                    }
                    var next = cells.get(BlockPos.offset(cell.key, direction));
                    if (next != null && next.owner < 0 && (rigidHull
                            || !HullFairings.isPanel(next.state) && rigid(support, next.state, direction))) {
                        next.owner = index;
                        pending.add(next);
                    }
                }
            }
            regions.add(region);
        }

        if (rigidHull) {
            return new Partition(regions, owners, Map.of(), null);
        }
        var cuts = new LinkedHashMap<RegionPair, Set<CutFace>>();
        BlockPos bypass = null;
        for (var face : faces) {
            int first = face.from().owner;
            int second = face.to().owner;
            if (first == second) {
                if (bypass == null) {
                    bypass = face.from().pos;
                }
                continue;
            }
            var pair = new RegionPair(Math.min(first, second), Math.max(first, second));
            var cut = first < second ? new CutFace(face.from().pos, face.normal())
                    : new CutFace(face.to().pos, face.normal().getOpposite());
            cuts.computeIfAbsent(pair, key -> new LinkedHashSet<>()).add(cut);
        }
        var shrouds = shroudContacts(hull);
        for (var contacts : shrouds) {
            for (var face : contacts) {
                var pair = regionPair(owners, face);
                var cut = cuts.get(pair);
                if (cut != null) {
                    cut.add(orientedFace(owners, pair, face));
                }
            }
        }
        if (bypass == null) {
            var warnings = shroudBypasses(shrouds, owners, face -> cuts.containsKey(regionPair(owners, face)));
            if (!warnings.isEmpty()) {
                bypass = warnings.getFirst().block();
            }
        }
        return HullFairings.split(structure, new Partition(regions, owners, cuts, bypass), origin, seams, fairings,
                maxNoseHeight);
    }

    private static Long2ObjectOpenHashMap<Cell> indexCells(Map<BlockPos, BlockState> structure) {
        var cells = new Long2ObjectOpenHashMap<Cell>(structure.size());
        structure.forEach((pos, state) -> {
            var cell = new Cell(pos, state);
            cells.put(cell.key, cell);
        });
        return cells;
    }

    private static List<PlaneFace> planeFaces(Map<BlockPos, BlockState> structure, Long2ObjectOpenHashMap<Cell> cells) {
        var faces = new ArrayList<PlaneFace>();
        // Seed in structure order so a fully marked plane keeps its original anchor and face order.
        for (var entry : structure.entrySet()) {
            if (!structural(entry.getValue())) {
                continue;
            }
            Direction direction = separationNormal(entry.getValue());
            if (direction == null) {
                continue;
            }
            var from = cells.get(entry.getKey().asLong());
            var to = cells.get(BlockPos.offset(from.key, direction));
            if (to != null && structural(to.state)) {
                if (direction.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
                    addPlaneFace(faces, from, to, direction);
                } else {
                    addPlaneFace(faces, to, from, direction.getOpposite());
                }
            }
        }
        for (int i = 0; i < faces.size(); i++) {
            var face = faces.get(i);
            var normal = face.normal();
            for (Direction side : SIDES) {
                if (side.getAxis() == normal.getAxis()) {
                    continue;
                }
                var from = cells.get(BlockPos.offset(face.from().key, side));
                if (from != null && (from.cutSides & sideBit(normal)) == 0 && structural(from.state)) {
                    var to = cells.get(BlockPos.offset(face.to().key, side));
                    if (to != null && structural(to.state)) {
                        addPlaneFace(faces, from, to, normal);
                    }
                }
            }
        }
        return faces;
    }

    public static Set<CutFace> noseConeCuts(Map<BlockPos, BlockState> structure) {
        if (structure.values().stream().noneMatch(state -> {
            var normal = separationNormal(state);
            return normal != null && normal.getAxis().isHorizontal();
        })) {
            return Set.of();
        }
        var cuts = new HashSet<CutFace>();
        for (var face : planeFaces(structure, indexCells(structure))) {
            if (face.normal().getAxis().isHorizontal()) {
                cuts.add(new CutFace(face.from().pos, face.normal()));
                cuts.add(new CutFace(face.to().pos, face.normal().getOpposite()));
            }
        }
        return cuts;
    }

    static boolean noseConeSupport(@Nullable BlockState state) {
        return structural(state) && !NoseConeBlock.isMarker(state);
    }

    private static void addPlaneFace(List<PlaneFace> faces, Cell from, Cell to, Direction normal) {
        int bit = sideBit(normal);
        if ((from.cutSides & bit) == 0) {
            from.cutSides |= bit;
            to.cutSides |= sideBit(normal.getOpposite());
            faces.add(new PlaneFace(from, to, normal));
        }
    }

    private static int sideBit(Direction direction) {
        return 1 << direction.ordinal();
    }

    private static boolean rigid(@Nullable Direction support, BlockState neighbor, Direction direction) {
        var otherSupport = InterstageShroudBlock.supportFace(neighbor);
        if (support == null) {
            return otherSupport == null || otherSupport == direction.getOpposite();
        }
        return otherSupport != null || support == direction;
    }

    private static boolean structural(@Nullable BlockState state) {
        return state != null && !state.isAir() && !(state.getBlock() instanceof InterstageShroudBlock)
                && !HullFairings.isPanel(state);
    }

    private static boolean shroud(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof InterstageShroudBlock && !HullFairings.isPanel(state);
    }

    private static List<List<CutFace>> shroudContacts(Map<BlockPos, BlockState> structure) {
        var shells = new ArrayList<List<CutFace>>();
        var seen = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        for (var entry : structure.entrySet()) {
            if (!shroud(entry.getValue()) || !seen.add(entry.getKey())) {
                continue;
            }
            var contacts = new ArrayList<CutFace>();
            pending.add(entry.getKey());
            while (!pending.isEmpty()) {
                var pos = pending.remove();
                var support = InterstageShroudBlock.supportFace(structure.get(pos));
                for (var side : SIDES) {
                    var adjacent = pos.relative(side);
                    var neighbor = structure.get(adjacent);
                    if (structural(neighbor) && side != support) {
                        contacts.add(new CutFace(pos, side));
                    } else if (shroud(neighbor) && seen.add(adjacent)) {
                        pending.add(adjacent);
                    }
                }
            }
            shells.add(contacts);
        }
        return shells;
    }

    private static List<CutFace> shroudBypasses(List<List<CutFace>> shells, Map<BlockPos, Integer> owners,
            Predicate<CutFace> staged) {
        var warnings = new ArrayList<CutFace>();
        for (var contacts : shells) {
            boolean hasCut = contacts.stream().anyMatch(staged);
            for (var face : contacts) {
                var pair = regionPair(owners, face);
                // Same-stage contacts are harmless once this shell has a staged joint.
                if (!hasCut || pair.first() != pair.second() && !staged.test(face)) {
                    warnings.add(face);
                }
            }
        }
        return warnings;
    }

    /** Build preview warnings using the layout's saved node ownership and staged faces. */
    public static List<CutFace> bypassedFaces(Map<BlockPos, BlockState> structure, Map<BlockPos, Integer> owners,
            List<CutFace> stagedFaces) {
        var warnings = new ArrayList<CutFace>();
        for (var face : planeFaces(structure, indexCells(structure))) {
            if (owners.get(face.from().pos).equals(owners.get(face.to().pos))) {
                warnings.add(new CutFace(face.from().pos, face.normal()));
            }
        }
        var staged = new HashSet<CutFace>();
        for (var face : stagedFaces) {
            staged.add(canonicalFace(face));
        }
        warnings.addAll(shroudBypasses(shroudContacts(structure), owners, face -> staged.contains(canonicalFace(face))));
        return warnings;
    }

    private static RegionPair regionPair(Map<BlockPos, Integer> owners, CutFace face) {
        int first = owners.get(face.block());
        int second = owners.get(face.block().relative(face.normal()));
        return new RegionPair(Math.min(first, second), Math.max(first, second));
    }

    private static CutFace orientedFace(Map<BlockPos, Integer> owners, RegionPair pair, CutFace face) {
        return owners.get(face.block()) == pair.first() ? face : oppositeFace(face);
    }

    static void addCut(Partition partition, CutFace face) {
        var pair = regionPair(partition.owners(), face);
        partition.cuts().computeIfAbsent(pair, key -> new LinkedHashSet<>()).add(orientedFace(partition.owners(), pair, face));
    }

    private static CutFace canonicalFace(CutFace face) {
        return face.normal().getAxisDirection() == Direction.AxisDirection.POSITIVE ? face : oppositeFace(face);
    }

    private static CutFace oppositeFace(CutFace face) {
        return new CutFace(face.block().relative(face.normal()), face.normal().getOpposite());
    }

    private static boolean canRemoveBlock(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        return level.mayInteract(player, pos)
                && !CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled();
    }

    private static boolean removeStructure(ServerLevel level, Map<BlockPos, BlockState> structure) {
        // Removing a support must not drop other members of the same batch as loot.
        List<Map.Entry<BlockPos, BlockState>> removed = new ArrayList<>(structure.size());
        for (var entry : structure.entrySet()) {
            BlockPos pos = entry.getKey();
            if (level.getBlockState(pos) != entry.getValue()
                    || !level.setBlock(pos, Blocks.AIR.defaultBlockState(), BATCH_UPDATE_FLAGS)) {
                for (var restore : removed) {
                    level.setBlock(restore.getKey(), restore.getValue(), BATCH_UPDATE_FLAGS);
                }
                return false;
            }
            removed.add(entry);
        }
        structure.forEach((pos, state) -> level.blockUpdated(pos, state.getBlock()));
        return true;
    }

    static int closestCommandNode(List<Node> nodes, Vec3 click) {
        int closest = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            if (!node.isCommandNode()) {
                continue;
            }
            double distance = node.hull() == null ? node.bounds().getCenter().distanceToSqr(click)
                    : node.hull().commandDistanceSquared(click.subtract(Vec3.atLowerCornerOf(node.hullOrigin())));
            if (distance < nearest) {
                closest = i;
                nearest = distance;
            }
        }
        return closest;
    }

    static ShipDesign defaultStages(ShipDesign design) {
        // Rigidly attached parts share depth, ignition and the same tank group.
        int[] groups = StagePerformance.tankGroups(design);
        var fairings = HullFairings.groups(design).stream().filter(HullFairings.Group::valid).toList();
        var fairingLinks = new BitSet(design.links().size());
        for (var fairing : fairings) {
            fairing.links().forEach(fairingLinks::set);
        }
        int[] depths = new int[groups.length];
        Arrays.fill(depths, -1);
        depths[groups[0]] = 0;
        int deepest = 0;
        var pending = new ArrayDeque<Integer>();
        pending.add(groups[0]);
        while (!pending.isEmpty()) {
            int group = pending.remove();
            for (int i = 0; i < design.links().size(); i++) {
                if (fairingLinks.get(i)) {
                    continue;
                }
                var link = design.links().get(i);
                int first = groups[link.first().node()];
                int second = groups[link.second().node()];
                int next = first == group ? second : second == group ? first : -1;
                if (next >= 0 && depths[next] < 0) {
                    depths[next] = depths[group] + 1;
                    deepest = Math.max(deepest, depths[next]);
                    pending.add(next);
                }
            }
        }
        int[] linkStages = new int[design.links().size()];
        Arrays.fill(linkStages, -1);
        int last = deepest;
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            if (link.separable() && !fairingLinks.get(i)) {
                int depth = Math.max(depths[groups[link.first().node()]], depths[groups[link.second().node()]]);
                linkStages[i] = deepest - depth + 1;
                last = Math.max(last, linkStages[i]);
            }
        }
        int parachuteStage = last + 1;
        var engines = new BitSet(groups.length);
        for (int i = 0; i < groups.length; i++) {
            if (design.nodes().get(i).hasType(PartType.ENGINE)) {
                engines.set(groups[i]);
            }
        }
        var insertions = new HashMap<Integer, List<HullFairings.Group>>();
        for (var fairing : fairings) {
            int supportGroup = groups[fairing.support()];
            int before = engines.get(supportGroup) ? deepest - depths[supportGroup] + 1 : parachuteStage;
            insertions.computeIfAbsent(before, key -> new ArrayList<>()).add(fairing);
            for (int lobe : fairing.nodes()) {
                depths[groups[lobe]] = depths[supportGroup];
            }
        }
        int[] shifted = new int[parachuteStage + 1];
        int stage = 0;
        for (int i = 0; i < shifted.length; i++) {
            for (var fairing : insertions.getOrDefault(i, List.of())) {
                for (int link : fairing.links()) {
                    linkStages[link] = stage;
                }
                stage++;
            }
            shifted[i] = stage++;
        }
        var links = new ArrayList<Link>();
        for (int i = 0; i < design.links().size(); i++) {
            var link = design.links().get(i);
            int original = linkStages[i];
            links.add(original < 0 ? link : link.withStage(fairingLinks.get(i) ? original : shifted[original]));
        }
        int stages = shifted[parachuteStage];
        var nodes = new ArrayList<Node>();
        for (int i = 0; i < groups.length; i++) {
            var node = design.nodes().get(i);
            boolean parachute = node.hasType(PartType.PARACHUTE);
            int ignition = node.hasType(PartType.ENGINE) ? shifted[deepest - depths[groups[i]]] : -1;
            nodes.add(node.withStages(ignition, parachute ? shifted[parachuteStage] : -1));
            if (parachute) {
                stages = shifted[parachuteStage] + 1;
            }
        }
        return new ShipDesign(nodes, links, stages);
    }

    private static Component unsupported(BlockState state) {
        return message("hull_unsupported", state.getBlock().getName());
    }

    private static Component message(String key, Object... arguments) {
        return Component.translatable("assembly.blockspaceprogram." + key, arguments);
    }

    record Target(ServerLevel level, BlockPos start, Vec3 click) {
        boolean canUse(Player player) {
            return player.level() == level && player.getAbilities().mayBuild && !player.isSpectator()
                    && player.canInteractWithBlock(start, 0) && level.mayInteract(player, start);
        }
    }

    record Inspection(@Nullable Snapshot snapshot, @Nullable Component error) {
        private static Inspection rejected(String key, Object... arguments) {
            return new Inspection(null, message(key, arguments));
        }
    }

    record Snapshot(ShipDesign design, Map<BlockPos, BlockState> blocks,
                    Map<WorldAssembly.Group, List<PlacedPartEntity>> groups, List<PlacedPartEntity> parts,
                    List<Node> partNodes, @Nullable BlockPos bypass, Map<BlockPos, Axis> fairingSeams,
                    List<Interstage.Option> interstages, List<BlockPos> noseObstructions, @Nullable Component noseWarning) {}

    private static final class Cell {
        private final BlockPos pos;
        private final BlockState state;
        private final long key;
        private int cutSides;
        private int owner = -1;

        private Cell(BlockPos pos, BlockState state) {
            this.pos = pos;
            this.state = state;
            this.key = pos.asLong();
        }
    }

    private record PlaneFace(Cell from, Cell to, Direction normal) {}

    record RegionPair(int first, int second) {}

    record Partition(List<Map<BlockPos, BlockState>> regions, Map<BlockPos, Integer> owners,
                     Map<RegionPair, Set<CutFace>> cuts, @Nullable BlockPos bypass,
                     Map<Integer, List<SmoothFairingHulls.Slice>> fairingSlices, Set<BlockPos> absorbedNoses) {
        Partition(List<Map<BlockPos, BlockState>> regions, Map<BlockPos, Integer> owners,
                Map<RegionPair, Set<CutFace>> cuts, @Nullable BlockPos bypass) {
            this(regions, owners, cuts, bypass, new HashMap<>(), new HashSet<>());
        }
    }
}
