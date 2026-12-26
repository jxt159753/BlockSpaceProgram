package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock.separationNormal;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.github.jxt159753.blockspaceprogram.part.SlideRailBlock;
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
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;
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

    public static boolean isInteractive(BlockState state) {
        return state.is(HULL_INTERACTIVE) && !DockingInterfaceBlock.isPort(state);
    }

    static Inspection inspect(Target target) {
        return inspect(target, Map.of());
    }

    static Inspection inspect(Target target, Map<BlockPos, Axis> seams) {
        var level = target.level();
        var start = target.start();
        var click = target.click();
        var wrapping = WorldWrapping.in(level);
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var flood = new HullFlood(level, wrapping, structure);
        Component rejection = flood.start(start);
        if (rejection != null) {
            return new Inspection(null, rejection);
        }

        Vec3 origin = Vec3.atLowerCornerOf(start);
        int initialBlocks = structure.size();
        var contacts = new HashMap<PlacedPartEntity, List<HullContact>>();
        var groups = new LinkedHashMap<WorldAssembly.Group, List<PlacedPartEntity>>();
        rejection = collectParts(level, start, flood, groups, contacts);
        if (rejection != null) {
            return new Inspection(null, rejection);
        }
        var parts = groups.values().stream().flatMap(List::stream).toList();
        if (parts.stream().anyMatch(part -> sharesCell(wrapping.nearestCopy(origin, part.getBoundingBox()), structure))) {
            return Inspection.rejected("hull_collision");
        }
        contacts.replaceAll((part, faces) -> faces.stream()
                .filter(face -> fullHullFace(level, structure.get(face.block()), face)).toList());
        var attached = worldParts(parts, contacts, groups, origin, wrapping);
        var layout = build(structure, start, click, attached, seams, level.getHeight(), ShipDesign.MAX_HULL_NODES, true,
                structure.size() == initialBlocks,
                (marker, shell, cells, blocked) ->
                        MarkerShellAssembly.findWorldObstructions(level, start, wrapping, marker, shell, cells, blocked));
        var design = layout.design();
        if (design == null) {
            return new Inspection(null, layout.error());
        }
        design = WorldAssembly.get(level).recoverJoints(design, structure, start, wrapping);
        if (design.flightLayoutBytes(level.registryAccess()) > ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
            return Inspection.rejected("hull_layout_limit");
        }
        return new Inspection(new Snapshot(design, structure, groups, parts, attached.design().nodes(),
                layout.partition().bypass(), layout.seams(), layout.interstages(), layout.diagnostics()), layout.error());
    }

    /** Builds the same hull graph for a surveyed world and for an assembly table. */
    static Layout build(Map<BlockPos, BlockState> structure, BlockPos origin, Vec3 selection,
            AttachedParts parts, Map<BlockPos, Axis> seams, int maxHeight, int maxHullNodes, boolean requireCommand,
            boolean faceConnected, MarkerShellAssembly.Obstructions obstructions) {
        var partition = split(structure, faceConnected);
        if (partition.regions().size() > maxHullNodes
                || parts.design().nodes().size() + partition.regions().size() > ShipDesign.MAX_ASSEMBLY_NODES) {
            return Layout.rejected(message("hull_node_limit", maxHullNodes));
        }
        var dockingDiagnostics = new ArrayList<AssemblyDiagnostic>();
        List<HullRegion> regions;
        try {
            regions = partition.regions().stream().map(region -> HullRegion.capture(region, origin, selection, dockingDiagnostics))
                    .toList();
        } catch (ModularEngines.SharedNozzle error) {
            return Layout.rejected(message("hull_shared_nozzle"));
        } catch (ModularEngines.InvalidChamberSquare error) {
            return Layout.rejected(error.message());
        } catch (IllegalStateException error) {
            return Layout.rejected(message("hull_mass"));
        }
        var graph = design(regions, partition, structure, origin, parts);
        var envelopes = EnvelopeFairings.attach(graph.design(), structure, origin, seams, partition,
                ShellMaterial.get(ShellMaterial.Kind.FAIRING), NoseConeStyles.server());
        var markerShells = MarkerShellAssembly.attach(envelopes.design(), structure, partition.owners(),
                parts.design().nodes().size(), origin, maxHeight, obstructions);
        var raw = markerShells.design();
        var fairings = HullFairings.groups(raw);
        var diagnostics = new ArrayList<>(envelopes.diagnostics());
        diagnostics.addAll(markerShells.diagnostics());
        diagnostics.addAll(dockingDiagnostics);
        diagnostics.addAll(bypassDiagnostics(structure, origin, partition));
        var jointProblem = partition.jointProblem() == null ? graph.problem() : partition.jointProblem();
        if (jointProblem != null) {
            jointProblem = new ShipJoints.Problem(jointProblem.message(), localFaces(jointProblem.faces(), origin));
        } else {
            jointProblem = ShipJoints.check(raw, ShipJoints.configuredLimit());
        }
        if (jointProblem != null) {
            diagnostics.addFirst(new AssemblyDiagnostic(AssemblyDiagnostic.Severity.ERROR,
                    jointProblem.message(), List.of(), jointProblem.faces()));
        }
        int root = closestCommandNode(raw.nodes(), selection.subtract(Vec3.atLowerCornerOf(origin)));
        if (root < 0) {
            if (requireCommand && AssemblyDiagnostic.firstError(diagnostics) == null) {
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
            return Layout.rejected(message("hull_start"));
        }
        var ordered = raw.subset(order, Set.of(), BlockPos.ZERO);
        var reachable = ordered.tree(Set.of());
        if (reachable.size() != ordered.nodes().size()) {
            var connected = new BitSet(order.size());
            reachable.forEach(branch -> connected.set(branch.node()));
            for (int index = connected.nextClearBit(0); index < order.size(); index = connected.nextClearBit(index + 1)) {
                var hull = ordered.nodes().get(index).hull();
                if (hull != null) {
                    var cells = new ArrayList<BlockPos>();
                    var offset = ordered.nodes().get(index).hullOrigin();
                    hull.forEachBlock((cell, state) -> {
                        if (cells.size() < MarkerShellAssembly.MAX_HIGHLIGHTS) {
                            cells.add(cell.offset(offset));
                        }
                    });
                    diagnostics.add(new AssemblyDiagnostic(AssemblyDiagnostic.Severity.ERROR,
                            message("hull_disconnected"), cells, List.of()));
                }
            }
            return Layout.rejected(diagnostics, message("world_group"));
        }
        var design = defaultStages(ordered);
        if (design.stageCount() > ShipDesign.MAX_STAGES) {
            return Layout.rejected(message("hull_invalid_stages"));
        }
        if (!design.isValidLayout()) {
            return Layout.rejected(diagnostics, message("world_group"));
        }
        var appliedSeams = new HashMap<BlockPos, Axis>();
        for (var fairing : fairings) {
            var id = fairing.id();
            Axis alternate = HullFairings.ejectionAxis(fairing.axis(), null);
            if (seams.get(id) == alternate) {
                appliedSeams.put(id, alternate);
            }
        }
        return new Layout(design, partition, Interstage.find(design, structure, origin),
                AssemblyDiagnostic.limited(diagnostics), Map.copyOf(appliedSeams));
    }

    record HullContact(BlockPos block, Vec3 point, Direction normal, int marker) {
        @Nullable
        static HullContact match(Node part, BlockPos cell, BlockPos origin, Direction normal, int marker) {
            Vec3 point = marker >= 0 ? ShipPlacement.hullSeparatorContact(part, marker, cell, normal)
                    : ShipPlacement.fitsHullFace(part, cell, normal) ? Vec3.atCenterOf(cell).relative(normal, 0.5) : null;
            return point == null ? null : new HullContact(cell.offset(origin), point, normal, marker);
        }

        boolean separates(BlockState state) {
            return marker >= 0 || ShipPlacement.markedHullFace(state, normal);
        }
    }

    record HullBlockView(Function<BlockPos, BlockState> stateAt) implements BlockGetter {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            var state = stateAt.apply(pos);
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getHeight() {
            return DimensionType.Y_SIZE;
        }

        @Override
        public int getMinBuildHeight() {
            return DimensionType.MIN_Y;
        }
    }

    record AttachedParts(ShipDesign design, Map<Integer, List<HullContact>> contacts) {
        static final AttachedParts EMPTY = new AttachedParts(ShipDesign.EMPTY, Map.of());
    }

    record Layout(@Nullable ShipDesign design, @Nullable Partition partition, List<Interstage.Option> interstages,
                  List<AssemblyDiagnostic> diagnostics, Map<BlockPos, Axis> seams) {
        static Layout rejected(Component error) {
            return new Layout(null, null, List.of(), List.of(AssemblyDiagnostic.error(error)), Map.of());
        }

        private static Layout rejected(List<AssemblyDiagnostic> diagnostics, Component fallback) {
            if (AssemblyDiagnostic.firstError(diagnostics) == null) {
                diagnostics.add(AssemblyDiagnostic.error(fallback));
            }
            return new Layout(null, null, List.of(), AssemblyDiagnostic.limited(diagnostics), Map.of());
        }

        @Nullable Component error() {
            return AssemblyDiagnostic.firstError(diagnostics);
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
        data.consumeJoints(snapshot.blocks().keySet(), wrapping);
        var flight = ship.activeFlight();
        if (flight != null) {
            flight.initializeLandingLegs();
        }
        player.displayClientMessage(snapshot.bypass() == null ? message("world_assembled")
                : message("hull_bypassed", wrapping.fold(snapshot.bypass()).toShortString()), true);
        return null;
    }

    @Nullable
    static Component collect(Level level, BlockPos start, Map<BlockPos, BlockState> structure,
            WorldWrapping.XAxis wrapping) {
        return new HullFlood(level, wrapping, structure).start(start);
    }

    private static final class HullFlood {
        private final Level level;
        private final WorldWrapping.XAxis wrapping;
        private final Map<BlockPos, BlockState> structure;
        private final int limit = ShipServerConfig.MAX_HULL_BLOCKS.get();
        private final Set<BlockPos> seen = new HashSet<>();
        private final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        @Nullable private BlockState unsupported;

        private HullFlood(Level level, WorldWrapping.XAxis wrapping, Map<BlockPos, BlockState> structure) {
            this.level = level;
            this.wrapping = wrapping;
            this.structure = structure;
        }

        @Nullable
        private Component start(BlockPos start) {
            if (!loaded(start)) {
                return message("world_bounds");
            }
            var state = level.getBlockState(start);
            if (isBoundary(state)) {
                return message("hull_start");
            }
            if (!HullBlock.canCapture(level, start, state)) {
                return unsupported(state);
            }
            seen.add(wrapping.fold(start));
            structure.put(start, state);
            pending.add(start);
            return expand();
        }

        @Nullable
        private Component expand() {
            while (!pending.isEmpty()) {
                var pos = pending.removeFirst();
                for (var direction : SIDES) {
                    var next = pos.relative(direction);
                    if (!level.isInWorldBounds(next) || !seen.add(wrapping.fold(next))) {
                        continue;
                    }
                    if (!loaded(next)) {
                        return message("world_bounds");
                    }
                    var state = level.getBlockState(next);
                    if (!isBoundary(state)) {
                        var error = capture(next, state);
                        if (error != null) {
                            return error;
                        }
                    }
                }
            }
            return unsupported == null ? null : unsupported(unsupported);
        }

        private boolean loaded(BlockPos pos) {
            return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
        }

        @Nullable
        private Component capture(BlockPos pos, BlockState state) {
            if (!HullBlock.canCapture(level, pos, state)) {
                if (unsupported == null) {
                    unsupported = state;
                }
                return null;
            }
            // Keep the geometry in the continuous frame around the selected block.
            structure.put(pos, state);
            pending.addLast(pos);
            return structure.size() > limit ? message("hull_too_large", limit) : null;
        }

        @Nullable
        private Component addPartFaces(List<HullContact> contacts) {
            for (var face : contacts) {
                var block = face.block();
                if (face.marker() >= 0 || !level.isInWorldBounds(block) || !loaded(block) || seen.contains(wrapping.fold(block))) {
                    continue;
                }
                var state = level.getBlockState(block);
                if (!isBoundary(state) && fullHullFace(level, state, face)) {
                    seen.add(wrapping.fold(block));
                    var error = capture(block, state);
                    if (error != null) {
                        return error;
                    }
                }
            }
            return null;
        }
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
    private static Component collectParts(ServerLevel level, BlockPos origin, HullFlood flood,
            Map<WorldAssembly.Group, List<PlacedPartEntity>> groups, Map<PlacedPartEntity, List<HullContact>> contacts) {
        var data = WorldAssembly.get(level);
        var expanded = new HashSet<WorldAssembly.Group>();
        int visited = 0;
        int partCount = 0;
        while (visited < flood.structure.size()) {
            // Only newly captured cells can bring another group into the survey.
            var bounds = flood.structure.keySet().stream().skip(visited).map(AABB::new).reduce(AABB::minmax).orElseThrow();
            visited = flood.structure.size();
            var nearby = new ArrayList<>(WorldPartPlacement.nearbyParts(level, bounds, flood.wrapping));
            nearby.sort(Comparator.comparing(PlacedPartEntity::getUUID));
            for (var part : nearby) {
                var box = flood.wrapping.nearestCopy(Vec3.atLowerCornerOf(origin), part.getBoundingBox());
                if (sharesCell(box, flood.structure)) {
                    return message("hull_collision");
                }
                var group = data.group(part);
                if (expanded.contains(group)) {
                    continue;
                }
                var faces = worldContacts(contacts, part, group, origin, flood.wrapping).stream()
                        .filter(face -> fullHullFace(level, flood.structure.get(face.block()), face)).toList();
                if (faces.isEmpty()) {
                    continue;
                }
                var members = groups.get(group);
                if (members == null) {
                    partCount += group.members().size();
                    if (partCount > ShipDesign.MAX_PARTS) {
                        return message("part_limit");
                    }
                    members = new ArrayList<>();
                    for (var member : group.members()) {
                        if (!(level.getEntity(member.id()) instanceof PlacedPartEntity placed) || !placed.isPickable()) {
                            return message("world_group");
                        }
                        members.add(placed);
                    }
                    groups.put(group, members);
                }
                // A part's own separation connector can attach with partial overlap. Only full faces extend the survey.
                if (faces.stream().anyMatch(face -> face.marker() < 0)) {
                    expanded.add(group);
                    for (var member : members) {
                        var error = flood.addPartFaces(worldContacts(contacts, member, group, origin, flood.wrapping));
                        if (error != null) {
                            return error;
                        }
                    }
                }
            }
            var error = flood.expand();
            if (error != null) {
                return error;
            }
        }
        return null;
    }

    private static List<HullContact> worldContacts(Map<PlacedPartEntity, List<HullContact>> contacts, PlacedPartEntity part,
            WorldAssembly.Group group, BlockPos origin, WorldWrapping.XAxis wrapping) {
        return contacts.computeIfAbsent(part, key -> hullContacts(
                Node.placed(key.part(), pose(key, Vec3.atLowerCornerOf(origin), wrapping)), origin,
                group.links(), group.indexOf(key.getUUID())));
    }

    static boolean fullHullFace(BlockGetter level, @Nullable BlockState state, HullContact face) {
        return state != null && Block.isFaceFull(state.getCollisionShape(level, face.block()), face.normal());
    }

    static List<HullContact> hullContacts(Node part, BlockPos origin, List<Link> links, int index) {
        var connectors = part.part().connectors();
        var markers = IntStream.range(0, connectors.size()).filter(marker -> connectors.get(marker).kind() == PartConnector.Kind.SEPARATION
                && links.stream().noneMatch(link -> link.uses(index, marker))).toArray();
        var contacts = new ArrayList<HullContact>();
        var bounds = part.bounds();
        for (var cell : WorldPartPlacement.coveredBlocks(bounds)) {
            for (var normal : SIDES) {
                var local = cell.relative(normal.getOpposite());
                if (bounds.intersects(new AABB(local))) {
                    continue;
                }
                for (int marker : markers) {
                    var contact = HullContact.match(part, local, origin, normal, marker);
                    if (contact != null) {
                        contacts.add(contact);
                    }
                }
                var contact = HullContact.match(part, local, origin, normal, -1);
                if (contact != null) {
                    contacts.add(contact);
                }
            }
        }
        return contacts;
    }

    private static AttachedParts worldParts(List<PlacedPartEntity> parts, Map<PlacedPartEntity, List<HullContact>> contacts,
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
        var attachments = new LinkedHashMap<Integer, List<HullContact>>();
        for (int index = 0; index < parts.size(); index++) {
            attachments.put(index, contacts.getOrDefault(parts.get(index), List.of()));
        }
        return new AttachedParts(new ShipDesign(nodes, links, stages), attachments);
    }

    private record HullGraph(ShipDesign design, @Nullable ShipJoints.Problem problem) {}

    private static HullGraph design(List<HullRegion> regions, Partition partition, Map<BlockPos, BlockState> structure,
            BlockPos start, AttachedParts parts) {
        var nodes = new ArrayList<>(parts.design().nodes());
        var links = new ArrayList<>(parts.design().links());
        int hullOffset = nodes.size();
        for (var region : regions) {
            nodes.add(Node.hull(region, BlockPos.ZERO));
        }
        partition.cuts().forEach((pair, faces) -> links.add(hullLink(hullOffset, pair, localFaces(faces, start), null)));
        parts.contacts().forEach((index, contacts) -> linkPart(nodes, links, index, contacts,
                block -> hullOffset + partition.owners().get(block), structure::get));
        var rigid = new ShipDesign(nodes, links, parts.design().stageCount());
        if (partition.joints().isEmpty()) {
            return new HullGraph(rigid, null);
        }
        var frame = new PartPose(start.multiply(4), OctahedralGroup.IDENTITY);
        var segments = ShipJoints.segmentIndices(rigid);
        IntUnaryOperator segment = region -> segments[hullOffset + region];
        var active = new ArrayList<Link>();
        ShipJoints.Problem problem = null;
        for (var plane : partition.joints()) {
            // A crossing separator may split a surface into several pairs of nodes on the same two rigid segments.
            var bySegmentPair = new LinkedHashMap<RegionPair, List<JointCut>>();
            for (var cut : plane) {
                var pair = RegionPair.of(segment.applyAsInt(cut.pair().first()), segment.applyAsInt(cut.pair().second()));
                bySegmentPair.computeIfAbsent(pair, key -> new ArrayList<>()).add(cut);
            }
            for (var group : bySegmentPair.values()) {
                var markers = group.stream().flatMap(cut -> cut.markers().stream())
                        .sorted(Comparator.comparing(mark -> mark.marker().pos)).toList();
                var reference = markers.getFirst();
                var anchor = group.stream().filter(cut -> cut.pair().equals(reference.pair())).findFirst().orElseThrow();
                var joint = combine(markers, anchor.pair(), segment);
                if (joint == null) {
                    if (problem == null) {
                        problem = new ShipJoints.Problem(message("joint_range"), markers.stream().map(JointMarker::face).toList());
                    }
                    joint = combine(List.of(reference), anchor.pair(), segment);
                }
                active.add(hullLink(hullOffset, anchor.pair(), localFaces(anchor.faces(), start), joint.relativeTo(frame)));
            }
        }
        active.sort(Comparator.comparing(link -> link.joint().blocks().getFirst()));
        links.addAll(active);
        return new HullGraph(new ShipDesign(nodes, links, rigid.stageCount()), problem);
    }

    private static List<CutFace> localFaces(Iterable<CutFace> faces, BlockPos origin) {
        var local = new ArrayList<CutFace>();
        faces.forEach(face -> local.add(new CutFace(face.block().subtract(origin), face.normal())));
        return local;
    }

    private static Link hullLink(int offset, RegionPair pair, List<CutFace> faces, @Nullable ShipJoint joint) {
        var anchor = faces.getFirst();
        var first = new Endpoint(offset + pair.first(), -1, anchor.normal(), anchor.center());
        var second = new Endpoint(offset + pair.second(), -1, anchor.normal().getOpposite(), anchor.center());
        return new Link(first, second, true, joint == null, joint == null ? 0 : -1, faces, joint);
    }

    static void linkPart(List<Node> nodes, List<Link> links, int partIndex, List<HullContact> contacts,
            ToIntFunction<BlockPos> owner, Function<BlockPos, BlockState> stateAt) {
        var part = nodes.get(partIndex);
        var faces = new ArrayList<>(contacts);
        // Prefer the part's own separator, then a marked hull face, then any full face.
        faces.sort(Comparator.comparing((HullContact face) -> face.marker() < 0)
                .thenComparing(face -> !face.separates(stateAt.apply(face.block()))));
        var linkedHulls = new BitSet();
        var usedMarkers = new BitSet();
        for (var face : faces) {
            int hullIndex = owner.applyAsInt(face.block());
            int marker = face.marker();
            if (linkedHulls.get(hullIndex) || marker >= 0 && usedMarkers.get(marker)) {
                continue;
            }
            linkedHulls.set(hullIndex);
            if (marker >= 0) {
                usedMarkers.set(marker);
            }
            Direction normal = face.normal();
            Vec3 point = face.point();
            var hull = new Endpoint(hullIndex, -1, normal, nodes.get(hullIndex).pose().localPoint(point));
            var attached = new Endpoint(partIndex, marker, part.pose().localDirection(normal.getOpposite()),
                    part.pose().localPoint(point));
            boolean separable = face.separates(stateAt.apply(face.block()));
            links.add(new Link(hull, attached, true, separable, separable ? 0 : -1));
        }
    }

    private static PartPose pose(PlacedPartEntity part, Vec3 origin, WorldWrapping.XAxis wrapping) {
        return new PartPose(PartPose.snap(wrapping.delta(origin, part.position())), part.rotation());
    }

    static Partition split(Map<BlockPos, BlockState> structure) {
        return split(structure, false);
    }

    static List<Map<BlockPos, BlockState>> smoothTankRegions(Map<BlockPos, BlockState> structure) {
        // In a connected hull, a second node requires a cut.
        for (var state : structure.values()) {
            if (!structural(state) || cutNormal(state) != null) {
                return split(structure).regions();
            }
        }
        return List.of(structure);
    }

    private static Partition split(Map<BlockPos, BlockState> structure, boolean faceConnected) {
        boolean rigidHull = structure.values().stream().distinct().allMatch(state -> structural(state) && cutNormal(state) == null);
        if (rigidHull && faceConnected && !structure.isEmpty()) {
            var owners = HashMap.<BlockPos, Integer>newHashMap(structure.size());
            structure.keySet().forEach(pos -> owners.put(pos, 0));
            return new Partition(List.of(structure), owners, Map.of(), Set.of(), List.of(), null);
        }
        var cells = indexCells(structure);
        var faces = rigidHull ? List.<PlaneFace>of() : planeFaces(structure, cells);
        var regions = new ArrayList<Map<BlockPos, BlockState>>();
        var owners = HashMap.<BlockPos, Integer>newHashMap(structure.size());
        var pending = new ArrayDeque<Cell>();
        for (BlockPos pos : structure.keySet()) {
            var start = cells.get(pos.asLong());
            if (start.owner >= 0) {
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
                for (Direction direction : SIDES) {
                    if ((cell.cutSides & sideBit(direction)) != 0) {
                        continue;
                    }
                    var next = cells.get(BlockPos.offset(cell.key, direction));
                    if (next != null && next.owner < 0) {
                        next.owner = index;
                        pending.add(next);
                    }
                }
            }
            regions.add(region);
        }

        if (rigidHull) {
            return new Partition(regions, owners, Map.of(), Set.of(), List.of(), null);
        }
        var jointPlanes = structure.values().stream().anyMatch(state -> JointBlock.output(state) != null)
                ? jointPlanes(faces) : List.<JointPlane>of();
        var activeFaces = new HashSet<PlaneFace>();
        jointPlanes.stream().filter(plane -> !plane.hasSeparator()).forEach(plane -> activeFaces.addAll(plane.faces()));
        var cuts = new LinkedHashMap<RegionPair, Set<CutFace>>();
        var bypasses = new LinkedHashSet<CutFace>();
        for (var face : faces) {
            if (activeFaces.contains(face)) {
                continue;
            }
            int first = face.from().owner;
            int second = face.to().owner;
            if (first == second) {
                bypasses.add(new CutFace(face.from().pos, face.normal()));
                continue;
            }
            cuts.computeIfAbsent(face.pair(), key -> new LinkedHashSet<>()).add(face.oriented());
        }
        var joints = new ArrayList<List<JointCut>>();
        ShipJoints.Problem problem = null;
        for (var plane : jointPlanes) {
            var planeCuts = new ArrayList<JointCut>();
            var result = jointCuts(plane, cells, planeCuts);
            if (!planeCuts.isEmpty()) {
                joints.add(planeCuts);
            }
            if (problem == null) {
                problem = result;
            }
        }
        return new Partition(regions, owners, cuts, bypasses, joints, problem);
    }

    private static List<JointPlane> jointPlanes(List<PlaneFace> faces) {
        var byFace = new HashMap<CutFace, PlaneFace>();
        faces.forEach(face -> byFace.put(new CutFace(face.from().pos, face.normal()), face));
        var visited = new HashSet<PlaneFace>();
        var planes = new ArrayList<JointPlane>();
        for (var start : faces) {
            if (!visited.add(start)) {
                continue;
            }
            var plane = new ArrayList<PlaneFace>();
            var markers = new ArrayList<JointMarker>();
            boolean separator = false;
            plane.add(start);
            for (int i = 0; i < plane.size(); i++) {
                var face = plane.get(i);
                var normal = face.normal();
                marker(markers, face.from(), face.to(), normal);
                marker(markers, face.to(), face.from(), normal.getOpposite());
                separator |= separationNormal(face.from().state) == normal
                        || separationNormal(face.to().state) == normal.getOpposite();
                for (var side : SIDES) {
                    if (side.getAxis() != normal.getAxis()) {
                        var neighbor = byFace.get(new CutFace(face.from().pos.relative(side), normal));
                        if (neighbor != null && visited.add(neighbor)) {
                            plane.add(neighbor);
                        }
                    }
                }
            }
            if (!markers.isEmpty()) {
                markers.sort(Comparator.comparing(mark -> mark.marker().pos));
                planes.add(new JointPlane(plane, markers, separator));
            }
        }
        return planes;
    }

    private static void marker(List<JointMarker> markers, Cell marker, Cell contact, Direction output) {
        if (marker.state.getBlock() instanceof JointBlock joint && JointBlock.output(marker.state) == output
                && JointBlock.engaged(marker.state, contact.state)) {
            markers.add(new JointMarker(marker, contact, output, joint.axis(marker.state), JointPerformance.lookup(marker.state)));
        }
    }

    @Nullable
    private static ShipJoints.Problem jointCuts(JointPlane plane, Long2ObjectOpenHashMap<Cell> cells, List<JointCut> joints) {
        var markers = plane.markers();
        var reference = markers.getFirst();
        if (plane.hasSeparator()) {
            return new ShipJoints.Problem(message("joint_separator"), markers.stream().map(JointMarker::face).toList());
        }
        boolean compatible = markers.stream().allMatch(reference::coaxial);
        ShipJoints.Problem problem = compatible ? null
                : new ShipJoints.Problem(message("joint_alignment"), markers.stream().map(JointMarker::face).toList());
        var byPair = new LinkedHashMap<RegionPair, List<JointMarker>>();
        for (var mark : markers) {
            if (mark.base().owner == mark.active().owner) {
                if (problem == null) {
                    problem = new ShipJoints.Problem(message("joint_bypass"), bypassPath(cells, mark.base(), mark.active()));
                }
            } else {
                byPair.computeIfAbsent(mark.pair(), key -> new ArrayList<>()).add(mark.withTravel(cells));
            }
        }
        var contacts = new HashMap<RegionPair, List<CutFace>>();
        for (var face : plane.faces()) {
            if (byPair.containsKey(face.pair())) {
                contacts.computeIfAbsent(face.pair(), key -> new ArrayList<>()).add(face.oriented());
            }
        }
        for (var entry : byPair.entrySet()) {
            var group = entry.getValue();
            joints.add(new JointCut(entry.getKey(), contacts.get(entry.getKey()), compatible ? group : List.of(group.getFirst())));
        }
        return problem;
    }

    @Nullable
    private static ShipJoint combine(List<JointMarker> markers, RegionPair pair, IntUnaryOperator segment) {
        var first = markers.getFirst();
        var performance = first.performance();
        double effort = 0, power = 0, speed = performance.maxSpeed();
        double min = Double.NEGATIVE_INFINITY, max = Double.POSITIVE_INFINITY;
        Vec3 lower = first.face().center(), upper = lower;
        for (var mark : markers) {
            boolean sameBase = segment.applyAsInt(first.base().owner) == segment.applyAsInt(mark.base().owner);
            var profile = sameBase == (first.axis() == mark.axis().getOpposite())
                    ? mark.performance().reverse() : mark.performance();
            effort += profile.maxEffort();
            power += profile.power();
            speed = Math.min(speed, profile.maxSpeed());
            min = Math.max(min, profile.min().orElse(Double.NEGATIVE_INFINITY));
            max = Math.min(max, profile.max().orElse(Double.POSITIVE_INFINITY));
            Vec3 point = mark.face().center();
            lower = new Vec3(Math.min(lower.x, point.x), Math.min(lower.y, point.y), Math.min(lower.z, point.z));
            upper = new Vec3(Math.max(upper.x, point.x), Math.max(upper.y, point.y), Math.max(upper.z, point.z));
        }
        if (min > max || !Double.isFinite(effort) || !Double.isFinite(power)) {
            return null;
        }
        // Choose the farther end of the common track, even if it differs from the first carriage's own preset.
        double target = first.carriage() ? (-min > max ? min : max) : Math.clamp(performance.defaultTarget(), min, max);
        var combined = new JointPerformance(performance.kind(), effort, speed,
                Double.isFinite(min) ? Optional.of(min) : Optional.empty(),
                Double.isFinite(max) ? Optional.of(max) : Optional.empty(), target, power);
        return new ShipJoint(first.base().owner == pair.first(), first.axis(), lower.add(upper).scale(0.5),
                markers.stream().map(mark -> mark.marker().pos).toList(), combined, target, speed, 0);
    }

    private static List<CutFace> bypassPath(Long2ObjectOpenHashMap<Cell> cells, Cell base, Cell active) {
        var parents = new HashMap<Cell, CutFace>();
        var pending = new ArrayDeque<Cell>();
        parents.put(base, null);
        pending.add(base);
        while (!pending.isEmpty() && !parents.containsKey(active)) {
            var cell = pending.remove();
            for (var side : SIDES) {
                if ((cell.cutSides & sideBit(side)) != 0) {
                    continue;
                }
                var next = cells.get(BlockPos.offset(cell.key, side));
                if (next != null && !parents.containsKey(next)) {
                    parents.put(next, new CutFace(cell.pos, side));
                    pending.add(next);
                }
            }
        }
        var path = new ArrayList<CutFace>();
        for (var cell = active; cell != base; ) {
            var step = parents.get(cell);
            path.add(step);
            cell = cells.get(step.block().asLong());
        }
        return path.reversed();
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
            Direction direction = cutNormal(entry.getValue());
            if (direction == null) {
                continue;
            }
            var from = cells.get(entry.getKey().asLong());
            var to = cells.get(BlockPos.offset(from.key, direction));
            if (to != null && structural(to.state) && JointBlock.engaged(from.state, to.state)) {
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

    public static Set<CutFace> markerCuts(Map<BlockPos, BlockState> structure) {
        boolean verticalJoints = structure.values().stream().anyMatch(state -> {
            var output = JointBlock.output(state);
            return output != null && output.getAxis().isVertical();
        });
        if (!verticalJoints && structure.values().stream().noneMatch(state -> {
            var output = cutNormal(state);
            return output != null && output.getAxis().isHorizontal();
        })) {
            return Set.of();
        }
        var cuts = new HashSet<CutFace>();
        var faces = planeFaces(structure, indexCells(structure));
        for (var face : faces) {
            if (face.normal().getAxis().isHorizontal()) {
                addMarkerCuts(cuts, face);
            }
        }
        if (verticalJoints) {
            for (var plane : jointPlanes(faces)) {
                if (!plane.hasSeparator() && plane.faces().getFirst().normal().getAxis().isVertical()) {
                    plane.faces().forEach(face -> addMarkerCuts(cuts, face));
                }
            }
        }
        return cuts;
    }

    private static void addMarkerCuts(Set<CutFace> cuts, PlaneFace face) {
        cuts.add(new CutFace(face.from().pos, face.normal()));
        cuts.add(new CutFace(face.to().pos, face.normal().getOpposite()));
    }

    @Nullable
    public static Direction cutNormal(BlockState state) {
        var joint = JointBlock.output(state);
        return joint == null ? separationNormal(state) : joint;
    }

    static boolean markerSupport(@Nullable BlockState state) {
        return structural(state) && !ShellMarkerBlock.isMarker(state);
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

    private static boolean structural(@Nullable BlockState state) {
        return state != null && !state.isAir();
    }

    private static List<AssemblyDiagnostic> bypassDiagnostics(Map<BlockPos, BlockState> structure, BlockPos origin,
            Partition partition) {
        if (partition.bypasses().isEmpty()) {
            return List.of();
        }
        var diagnostics = new ArrayList<AssemblyDiagnostic>();
        var patches = new HashMap<CutFace, List<CutFace>>();
        for (var entry : structure.entrySet()) {
            var normal = separationNormal(entry.getValue());
            if (normal == null || EnvelopeFairings.isBase(entry.getValue())) {
                continue;
            }
            var cut = canonicalFace(entry.getKey(), normal);
            if (!partition.bypasses().contains(cut)) {
                continue;
            }
            var faces = patches.get(cut);
            if (faces == null) {
                faces = bypassPatch(partition, cut);
                var local = faces.stream().limit(MarkerShellAssembly.MAX_HIGHLIGHTS)
                        .map(face -> new CutFace(face.block().subtract(origin), face.normal())).toList();
                faces.forEach(face -> patches.put(face, local));
                faces = local;
            }
            var path = shortestBypass(partition, cut.block(), cut.block().relative(cut.normal()));
            var cells = path.stream().limit(MarkerShellAssembly.MAX_HIGHLIGHTS).map(pos -> pos.subtract(origin)).toList();
            diagnostics.add(new AssemblyDiagnostic(AssemblyDiagnostic.Severity.WARNING,
                    message("hull_bypass_warning"), cells, faces));
            if (diagnostics.size() == AssemblyDiagnostic.MAX_ENTRIES) {
                break;
            }
        }
        return diagnostics;
    }

    private static List<CutFace> bypassPatch(Partition partition, CutFace seed) {
        var faces = new ArrayList<CutFace>();
        var visited = new HashSet<CutFace>();
        var normal = seed.normal();
        int owner = partition.owners().get(seed.block());
        faces.add(seed);
        visited.add(seed);
        for (int index = 0; index < faces.size(); index++) {
            for (var side : SIDES) {
                if (side.getAxis() == normal.getAxis()) {
                    continue;
                }
                var next = new CutFace(faces.get(index).block().relative(side), normal);
                if (partition.bypasses().contains(next) && partition.owners().get(next.block()) == owner && visited.add(next)) {
                    faces.add(next);
                }
            }
        }
        return faces;
    }

    private static CutFace canonicalFace(BlockPos pos, Direction normal) {
        return normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new CutFace(pos, normal)
                : new CutFace(pos.relative(normal), normal.getOpposite());
    }

    /** Finds the shortest block path in a region, following the same open faces used to split the hull. */
    static List<BlockPos> shortestBypass(Partition partition, BlockPos start, BlockPos end) {
        var owner = partition.owners().get(start);
        if (owner == null || !owner.equals(partition.owners().get(end))) {
            return List.of();
        }
        var parents = new HashMap<BlockPos, BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        parents.put(start, start);
        pending.add(start);
        while (!pending.isEmpty()) {
            var current = pending.remove();
            if (current.equals(end)) {
                var path = new ArrayList<BlockPos>();
                for (var cell = end; !cell.equals(start); cell = parents.get(cell)) {
                    path.add(cell);
                }
                path.add(start);
                return path.reversed();
            }
            for (var side : SIDES) {
                var next = current.relative(side);
                if (owner.equals(partition.owners().get(next)) && !partition.bypasses().contains(canonicalFace(current, side))
                        && parents.putIfAbsent(next, current) == null) {
                    pending.add(next);
                }
            }
        }
        return List.of();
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
        var fairings = HullFairings.groups(design);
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
                    List<Interstage.Option> interstages, List<AssemblyDiagnostic> diagnostics) {}

    private record RailSpan(BlockPos start, BlockPos end) {}

    private static final class Cell {
        private final BlockPos pos;
        private final BlockState state;
        private final long key;
        private int cutSides;
        private int owner = -1;
        @Nullable private RailSpan span;

        private Cell(BlockPos pos, BlockState state) {
            this.pos = pos;
            this.state = state;
            this.key = pos.asLong();
        }
    }

    private record PlaneFace(Cell from, Cell to, Direction normal) {
        RegionPair pair() {
            return RegionPair.of(from.owner, to.owner);
        }

        CutFace oriented() {
            return from.owner < to.owner ? new CutFace(from.pos, normal) : new CutFace(to.pos, normal.getOpposite());
        }
    }

    private record JointPlane(List<PlaneFace> faces, List<JointMarker> markers, boolean hasSeparator) {}

    private record JointMarker(Cell marker, Cell contact, Direction output, Direction axis, JointPerformance performance) {
        boolean carriage() {
            return marker.state.getBlock() instanceof JointBlock.Carriage;
        }

        Cell base() {
            return carriage() ? contact : marker;
        }

        Cell active() {
            return carriage() ? marker : contact;
        }

        JointMarker withTravel(Long2ObjectOpenHashMap<Cell> cells) {
            if (!carriage()) {
                return this;
            }
            // The node partition is final now. Cache each straight run once even under a whole row of carriages.
            if (contact.span == null) {
                var first = railEnd(cells, axis.getOpposite());
                var last = railEnd(cells, axis);
                var span = new RailSpan(first.pos, last.pos);
                for (var rail = first; rail != last; rail = cells.get(BlockPos.offset(rail.key, axis))) {
                    rail.span = span;
                }
                last.span = span;
            }
            int min = -contact.pos.distManhattan(contact.span.start());
            int max = contact.pos.distManhattan(contact.span.end());
            return new JointMarker(marker, contact, output, axis, performance.withTravel(min, max, -min > max ? min : max));
        }

        private Cell railEnd(Long2ObjectOpenHashMap<Cell> cells, Direction direction) {
            var rail = contact;
            while (true) {
                var next = cells.get(BlockPos.offset(rail.key, direction));
                if (next == null || next.owner != contact.owner || !SlideRailBlock.aligned(next.state, axis.getAxis())) {
                    return rail;
                }
                rail = next;
            }
        }

        RegionPair pair() {
            return RegionPair.of(marker.owner, contact.owner);
        }

        CutFace face() {
            return new CutFace(marker.pos, output);
        }

        boolean coaxial(JointMarker other) {
            if (performance.kind() != other.performance.kind() || carriage() != other.carriage()
                    || axis.getAxis() != other.axis.getAxis()) {
                return false;
            }
            return performance.kind() == JointPerformance.Kind.LINEAR || face().center().subtract(other.face().center())
                    .cross(Vec3.atLowerCornerOf(axis.getNormal())).lengthSqr() == 0;
        }
    }

    record JointCut(RegionPair pair, List<CutFace> faces, List<JointMarker> markers) {}

    record RegionPair(int first, int second) {
        static RegionPair of(int a, int b) {
            return new RegionPair(Math.min(a, b), Math.max(a, b));
        }
    }

    record Partition(List<Map<BlockPos, BlockState>> regions, Map<BlockPos, Integer> owners,
                     Map<RegionPair, Set<CutFace>> cuts, Set<CutFace> bypasses,
                     List<List<JointCut>> joints, @Nullable ShipJoints.Problem jointProblem) {
        @Nullable BlockPos bypass() {
            return bypasses.isEmpty() ? null : bypasses.iterator().next().block();
        }
    }
}
