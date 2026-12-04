package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class AssemblyHullEditor {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Direction[] SIDES = Direction.values();
    private static final Rotation[] SPINS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180,
            Rotation.COUNTERCLOCKWISE_90};

    private AssemblyHullEditor() {}

    public enum Operation { PLACE, REPLACE, REMOVE, ROTATE, SHAPE, PAINT, EXTRUDE }

    public record Request(Operation operation, BlockPos target, Direction face, Direction direction,
                          Scope scope, DyeColor color, int symmetry) {}

    public record Plan(Map<BlockPos, BlockState> blocks, @Nullable Component error) {
        static Plan rejected(String key) {
            return new Plan(Map.of(), message(key));
        }
    }

    public static final class Grid {
        private final ShipDesign design;
        private final Map<BlockPos, BlockState> blocks;
        private final Long2IntOpenHashMap owners;
        private final Set<BlockPos> collision;
        @Nullable private Set<BlockPos> insertionCollisions;
        @Nullable private Boolean faceConnected;

        public Grid(ShipDesign design) {
            this.design = design;
            blocks = new LinkedHashMap<>();
            owners = new Long2IntOpenHashMap(design.hullBlockCount());
            owners.defaultReturnValue(-1);
            collision = new HashSet<>();
            for (int i = 0; i < design.nodes().size(); i++) {
                var node = design.nodes().get(i);
                if (node.hull() != null) {
                    int owner = i;
                    var origin = node.hullOrigin();
                    node.hull().forEachBlock((pos, state) -> {
                        var cell = origin.offset(pos);
                        blocks.put(cell, state);
                        owners.put(cell.asLong(), owner);
                    });
                } else if (node.part() != null) {
                    collision.addAll(ShipCollisionLayout.rasterize(node.part(), node.pose().origin(), node.pose().rotation()).keySet());
                }
            }
        }

        public Plan plan(Request request, ItemStack brush, int limit) {
            var target = request.target();
            var state = blocks.get(target);
            return switch (request.operation()) {
                case PLACE, REPLACE -> place(request, brush, limit);
                case REMOVE -> state == null ? Plan.rejected("hull_edit_target") : new Plan(Map.of(target, AIR), null);
                case ROTATE -> {
                    if (state == null) {
                        yield Plan.rejected("hull_edit_target");
                    }
                    var result = ShipWrenchRotation.plan(blocks, target, state, request.scope(), limit, request.direction());
                    yield new Plan(result.changes(), result.error());
                }
                case SHAPE, PAINT -> appearance(request, state, limit);
                case EXTRUDE -> {
                    if (state == null) {
                        yield Plan.rejected("hull_edit_target");
                    }
                    var result = ShipWrenchExtrusion.plan(blocks, target, state, request.face(), limit, this::occupied);
                    Component error = result.error();
                    if (error == null && !result.blocked().isEmpty()) {
                        error = message("hull_edit_occupied");
                    }
                    if (error == null && blocks.size() + result.blocks().size() > limit) {
                        error = message("hull_too_large", limit);
                    }
                    yield new Plan(result.blocks(), error);
                }
            };
        }

        private Plan place(Request request, ItemStack brush, int limit) {
            if (!(brush.getItem() instanceof BlockItem item)) {
                return Plan.rejected("hull_edit_select_block");
            }
            boolean replace = request.operation() == Operation.REPLACE;
            boolean empty = design.nodes().isEmpty();
            var target = request.target();
            int owner = owners.get(target.asLong());
            if ((empty && replace) || (!empty && owner < 0)) {
                return Plan.rejected("hull_edit_target");
            }
            int count = empty ? 1 : request.symmetry();
            if (count != 1 && count != 2 && count != 4) {
                return Plan.rejected("hull_edit_symmetry_grid");
            }
            var cell = empty ? BlockPos.ZERO : replace ? target : target.relative(request.face());
            var defaults = item.getBlock().defaultBlockState();
            var directed = ShipWrenchRotation.orient(defaults, request.direction());
            Component error = HullAssembly.isBoundary(defaults) ? message("hull_edit_boundary", brush.getHoverName())
                    : !HullBlock.canCapture(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, defaults)
                            ? message("hull_unsupported", brush.getHoverName()) : null;
            if (error == null && directed == null) {
                var definition = defaults.getBlock().getStateDefinition();
                var facing = definition.getProperty("facing");
                var axis = definition.getProperty("axis");
                if (facing != null && facing.getValueClass() == Direction.class
                        || axis != null && axis.getValueClass() == Axis.class) {
                    error = message("hull_edit_bad_direction");
                }
            }
            var state = directed == null ? defaults : directed;
            Vec3 axis = empty ? Vec3.atCenterOf(cell) : design.nodes().get(owner).bounds().getCenter();
            var candidates = new LinkedHashMap<BlockPos, BlockState>();
            for (int i = 0; i < count; i++) {
                var spin = SPINS[i * 4 / count];
                var centered = Vec3.atCenterOf(cell);
                var relative = centered.subtract(axis);
                var position = switch (spin) {
                    case NONE -> centered;
                    case CLOCKWISE_90 -> new Vec3(axis.x - relative.z, centered.y, axis.z + relative.x);
                    case CLOCKWISE_180 -> new Vec3(axis.x - relative.x, centered.y, axis.z - relative.z);
                    case COUNTERCLOCKWISE_90 -> new Vec3(axis.x + relative.z, centered.y, axis.z - relative.x);
                };
                var copy = BlockPos.containing(position);
                var oriented = directed == null ? null : ShipWrenchRotation.orient(state, spin.rotate(request.direction()));
                var previous = candidates.putIfAbsent(copy, oriented == null ? state.rotate(spin) : oriented);
                if (error != null) {
                    continue;
                }
                if (position.distanceToSqr(Vec3.atCenterOf(copy)) > 1e-10) {
                    error = message("hull_edit_symmetry_grid");
                } else if (previous != null || (replace ? collision.contains(copy) : occupied(copy))) {
                    error = message("hull_edit_occupied");
                } else if (!empty && !blocks.containsKey(replace ? copy : copy.relative(spin.rotate(request.face()).getOpposite()))) {
                    error = message("hull_edit_symmetry_support");
                }
            }
            if (error == null && !replace && blocks.size() + candidates.size() > limit) {
                error = message("hull_too_large", limit);
            }
            return new Plan(candidates, error);
        }

        private Plan appearance(Request request, @Nullable BlockState state, int limit) {
            boolean shape = request.operation() == Operation.SHAPE;
            if (state == null || !(state.getBlock() instanceof ConnectedHullBlock)
                    && !(shape ? state.hasProperty(NoseConeBlock.STYLE) : NoseConeBlock.isVisible(state))) {
                return Plan.rejected("hull_edit_appearance");
            }
            var target = request.target();
            var selected = state.getBlock() instanceof ConnectedHullBlock hull
                    ? hull.collect(pos -> blocks.getOrDefault(pos, AIR), target, state, request.scope(), limit)
                    : new ConnectedHullBlock.Selection(Map.of(target, state), null);
            if (selected.error() != null) {
                return new Plan(Map.of(), selected.error());
            }
            var changed = shape ? ConnectedHullBlock.shaped(selected.blocks(), state)
                    : ConnectedHullBlock.painted(selected.blocks(), request.color());
            return new Plan(changed, null);
        }

        boolean faceConnected() {
            if (faceConnected == null) {
                faceConnected = checkFaceConnectivity();
            }
            return faceConnected;
        }

        private boolean checkFaceConnectivity() {
            if (owners.size() < 2) {
                return true;
            }
            var remaining = new LongOpenHashSet(owners.keySet());
            var pending = new LongArrayFIFOQueue();
            long first = remaining.iterator().nextLong();
            pending.enqueue(first);
            remaining.remove(first);
            while (!pending.isEmpty() && !remaining.isEmpty()) {
                long position = pending.dequeueLong();
                for (var side : SIDES) {
                    long next = BlockPos.offset(position, side);
                    if (remaining.remove(next)) {
                        pending.enqueue(next);
                    }
                }
            }
            return remaining.isEmpty();
        }

        private boolean additionsTouchHull(Set<BlockPos> edits) {
            for (var pos : edits) {
                if (blocks.containsKey(pos)) {
                    continue;
                }
                boolean attached = false;
                for (var side : SIDES) {
                    attached |= owners.containsKey(BlockPos.offset(pos.asLong(), side));
                }
                if (!attached) {
                    return false;
                }
            }
            return true;
        }

        boolean contains(BlockPos cell) {
            return blocks.containsKey(cell);
        }

        ShipDesign design() {
            return design;
        }

        Map<BlockPos, BlockState> blocks() {
            return blocks;
        }

        int owner(BlockPos cell) {
            return owners.get(cell.asLong());
        }

        boolean occupied(BlockPos cell) {
            return blocks.containsKey(cell) || collision.contains(cell);
        }

        boolean insertionOccupied(BlockPos cell) {
            return contains(cell) || insertionCollisionCells().contains(cell);
        }

        Set<BlockPos> insertionCollisionCells() {
            if (insertionCollisions == null) {
                insertionCollisions = new HashSet<>(collision);
                design.nodes().stream().filter(NoseConeAssembly::isNose)
                        .forEach(node -> insertionCollisions.addAll(NoseConeAssembly.cells(node)));
            }
            return insertionCollisions;
        }
    }

    record Settings(@Nullable BlockPos anchor, Map<BlockPos, Axis> seams, Set<BlockPos> disabledInterstages) {
        static final Settings EMPTY = new Settings(null, Map.of(), Set.of());

        Settings {
            seams = Map.copyOf(seams);
            disabledInterstages = Set.copyOf(disabledInterstages);
        }

        static Settings fromBlueprint(Grid grid) {
            ShipDesign design = grid.design;
            if (!design.hasHull()) {
                return EMPTY;
            }
            var seams = new HashMap<BlockPos, Axis>();
            for (var group : HullFairings.groups(design)) {
                var axis = group.axis();
                var alternate = HullFairings.ejectionAxis(axis, null);
                Axis ejection = design.nodes().get(group.nodes().getFirst()).pose().rotation()
                        .rotate(Direction.SOUTH).getAxis();
                if (ejection == HullFairings.seam(axis, null)) {
                    seams.put(group.id(), alternate);
                }
            }
            var disabled = new HashSet<BlockPos>();
            for (var option : Interstage.find(design, grid.blocks, BlockPos.ZERO)) {
                if (option.shell() != null && !hasInterstage(design, option)) {
                    disabled.add(option.id());
                }
            }
            return new Settings(AssemblyHullEditor.anchor(grid), seams, disabled);
        }
    }

    static List<Interstage.Option> interstages(Grid grid) {
        return grid.design.hasHull() ? Interstage.find(grid.design, grid.blocks, BlockPos.ZERO) : List.of();
    }

    static boolean hasInterstage(ShipDesign design, Interstage.Option option) {
        return design.links().stream().mapToInt(link -> link.other(option.support())).filter(index -> index >= 0)
                .mapToObj(design.nodes()::get).anyMatch(node -> node.shell() != null
                        && node.shell().kind() == ShellMaterial.Kind.INTERSTAGE
                        && option.shell() != null && node.pose().equals(option.shell().pose()));
    }

    @Nullable
    static BlockPos anchor(Grid grid) {
        if (grid.blocks.isEmpty()) {
            return null;
        }
        var root = grid.design.nodes().getFirst();
        var reference = root.hull() == null ? root.bounds().getCenter()
                : Vec3.atCenterOf(root.hullOrigin().offset(root.hull().firstBlock()));
        BlockPos closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var entry : grid.blocks.entrySet()) {
            if (entry.getValue().is(PartType.CONTROL_CORES)) {
                double candidate = reference.distanceToSqr(Vec3.atCenterOf(entry.getKey()));
                if (candidate < distance) {
                    closest = entry.getKey();
                    distance = candidate;
                }
            }
        }
        return closest == null ? grid.blocks.keySet().iterator().next() : closest;
    }

    static Result apply(Grid grid, Settings settings, Map<BlockPos, BlockState> edits, int limit) {
        var blocks = new LinkedHashMap<>(grid.blocks);
        BlockPos anchor = settings.anchor();
        if (blocks.isEmpty() && !edits.isEmpty()) {
            anchor = BlockPos.ZERO;
        }
        boolean removed = false;
        for (var edit : edits.entrySet()) {
            if (edit.getValue().isAir()) {
                blocks.remove(edit.getKey());
                removed = true;
            } else {
                blocks.put(edit.getKey(), edit.getValue());
            }
        }
        if (anchor == null || !blocks.containsKey(anchor)) {
            return new Result(ShipDesign.EMPTY, Settings.EMPTY, List.of(), List.of(), null, null, List.of());
        }
        if (removed) {
            keepConnected(blocks, anchor);
        }
        // Removals walk the anchor component. An addition touching the old hull preserves its connectivity.
        boolean faceConnected = removed || blocks.size() == 1 || grid.faceConnected() && grid.additionsTouchHull(edits.keySet());
        return rebuild(blocks, new Settings(anchor, settings.seams(), settings.disabledInterstages()),
                List.of(new StageSource(grid, PartPose.ROOT, 0)), 0, grid.design.stageCount(), Set.of(), limit, faceConnected);
    }

    static Result insert(Grid current, Settings settings, Grid incoming, List<PartPose> copies,
            Map<BlockPos, BlockState> additions, int limit) {
        int incomingStages = incoming.design.stageCount();
        int stages = current.design.stageCount() + incomingStages;
        if (stages > ShipDesign.MAX_STAGES) {
            return Result.rejected(settings, message("hull_invalid_stages"));
        }

        var blocks = new LinkedHashMap<>(current.blocks);
        blocks.putAll(additions);
        var sources = new ArrayList<StageSource>();
        sources.add(new StageSource(current, PartPose.ROOT, incomingStages));
        var incomingSettings = Settings.fromBlueprint(incoming);
        var seams = new HashMap<>(settings.seams());
        var disabledCuts = new HashSet<CutFace>();
        addDisabledCuts(current, settings, PartPose.ROOT, disabledCuts);
        for (var frame : copies) {
            sources.add(new StageSource(incoming, frame, 0));
            for (var fairing : HullFairings.groups(incoming.design)) {
                var seam = HullFairings.seam(fairing.axis(), incomingSettings.seams().get(fairing.id()));
                seams.putIfAbsent(BlueprintInsertion.cell(frame, fairing.id()), BlueprintInsertion.rotateAxis(frame.rotation(), seam));
            }
            addDisabledCuts(incoming, incomingSettings, frame, disabledCuts);
        }
        var anchor = settings.anchor() == null ? anchor(current) : settings.anchor();
        return rebuild(blocks, new Settings(anchor, seams, Set.of()), sources, incomingStages, stages, disabledCuts, limit,
                current.faceConnected() && incoming.faceConnected());
    }

    private static void addDisabledCuts(Grid grid, Settings settings, PartPose frame, Set<CutFace> disabledCuts) {
        if (settings.disabledInterstages().isEmpty()) {
            return;
        }
        for (var option : interstages(grid)) {
            if (settings.disabledInterstages().contains(option.id())) {
                var link = grid.design.links().get(option.link());
                var origin = grid.design.nodes().get(link.first().node()).hullOrigin();
                for (var face : link.cutFaces()) {
                    disabledCuts.add(transformedCut(frame, origin, face));
                }
            }
        }
    }

    private static Result rebuild(Map<BlockPos, BlockState> blocks, Settings settings, List<StageSource> sources,
            int incomingStages, int stages, Set<CutFace> disabledCuts, int limit, boolean faceConnected) {
        if (blocks.size() > limit) {
            return Result.rejected(settings, message("hull_too_large", limit));
        }
        var parts = attachedParts(sources, blocks.keySet());
        var collisions = new HashSet<BlockPos>();
        for (var part : parts.design().nodes()) {
            collisions.addAll(ShipCollisionLayout.rasterize(part.part(), part.pose().origin(), part.pose().rotation()).keySet());
        }
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(settings.anchor()), parts, settings.seams(),
                DimensionType.Y_SIZE, ShipDesign.MAX_ASSEMBLY_NODES, false, faceConnected, UnaryOperator.identity(),
                (marker, shell, cells, blocked) -> {
                    for (var pos : cells) {
                        if (collisions.contains(pos) || !pos.equals(marker) && blocks.containsKey(pos)) {
                            blocked.add(pos);
                        }
                    }
                });
        if (layout.design() == null) {
            return Result.rejected(settings, layout.error());
        }
        var staged = retainStages(sources, layout.design(), blocks, stages, incomingStages);
        var disabled = new HashSet<BlockPos>();
        for (var option : layout.interstages()) {
            var link = staged.links().get(option.link());
            var origin = staged.nodes().get(link.first().node()).hullOrigin();
            if (settings.disabledInterstages().contains(option.id()) || !disabledCuts.isEmpty() && link.cutFaces().stream()
                    .anyMatch(face -> disabledCuts.contains(transformedCut(PartPose.ROOT, origin, face)))) {
                disabled.add(option.id());
            }
        }
        var preview = layout.withInterstages(staged, disabled);
        boolean envelopeLimit = layout.error() != null && layout.error().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("assembly.blockspaceprogram.hull_envelope_node_limit");
        if (preview.statuses().containsValue(Interstage.Status.NODE_LIMIT) || envelopeLimit
                || layout.error() != null && preview.design().nodes().size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
            return Result.rejected(settings, message("hull_node_limit", ShipDesign.MAX_ASSEMBLY_NODES));
        }
        var applied = new Settings(settings.anchor(), layout.seams(), disabled);
        return new Result(preview.design(), applied, layout.interstages(), layout.noseObstructions(),
                layout.error(), layout.noseWarning(), layout.jointHighlights());
    }

    private static void keepConnected(Map<BlockPos, BlockState> blocks, BlockPos anchor) {
        var connected = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        pending.add(anchor);
        connected.add(anchor);
        while (!pending.isEmpty()) {
            var pos = pending.removeFirst();
            for (var face : SIDES) {
                var next = pos.relative(face);
                if (blocks.containsKey(next) && connected.add(next)) {
                    pending.addLast(next);
                }
            }
        }
        blocks.keySet().retainAll(connected);
    }

    private record StageSource(Grid grid, PartPose frame, int stageOffset) {}

    private static HullAssembly.AttachedParts attachedParts(List<StageSource> sources, Set<BlockPos> blocks) {
        var nodes = new ArrayList<Node>();
        var links = new ArrayList<Link>();
        var contacts = new LinkedHashMap<Integer, HullAssembly.HullContact>();
        for (var source : sources) {
            appendAttachedParts(source, blocks, nodes, links, contacts);
        }
        return new HullAssembly.AttachedParts(new ShipDesign(nodes, links, 1), contacts);
    }

    private static void appendAttachedParts(StageSource source, Set<BlockPos> blocks, List<Node> nodes,
            List<Link> links, Map<Integer, HullAssembly.HullContact> combinedContacts) {
        var design = source.grid().design;
        var frame = source.frame();
        var contacts = new LinkedHashMap<Integer, HullAssembly.HullContact>();
        var internal = new ArrayList<Link>();
        var parts = new LinkedHashSet<Integer>();
        for (var link : design.links()) {
            var first = design.nodes().get(link.first().node());
            var second = design.nodes().get(link.second().node());
            if (first.part() != null && second.part() != null) {
                internal.add(link);
            } else if (first.hull() != null && second.part() != null) {
                attach(contacts, blocks, frame, first, link.first(), link.second());
            } else if (second.hull() != null && first.part() != null) {
                attach(contacts, blocks, frame, second, link.second(), link.first());
            }
        }
        var pending = new ArrayDeque<>(contacts.keySet());
        parts.addAll(contacts.keySet());
        while (!pending.isEmpty()) {
            int index = pending.removeFirst();
            for (var link : internal) {
                int next = link.other(index);
                if (next >= 0 && parts.add(next)) {
                    pending.addLast(next);
                }
            }
        }
        var members = parts.stream().sorted().toList();
        int[] indices = ShipDesign.indices(design.nodes().size(), members);
        int offset = nodes.size();
        for (int member : members) {
            indices[member] += offset;
            var node = design.nodes().get(member);
            nodes.add(frame.equals(PartPose.ROOT) ? node : node.reframe(node.pose().in(frame), stage -> stage));
        }
        contacts.forEach((index, contact) -> combinedContacts.put(indices[index], contact));
        links.addAll(ShipDesign.remapLinks(internal, indices, Set.of()));
    }

    private static void attach(Map<Integer, HullAssembly.HullContact> contacts, Set<BlockPos> blocks, PartPose frame,
            Node hull, ShipDesign.Endpoint side, ShipDesign.Endpoint part) {
        Vec3 position = frame.point(hull.point(side.anchor()));
        var normal = frame.rotation().rotate(side.normal());
        var pos = BlockPos.containing(position.relative(normal, -0.5));
        if (blocks.contains(pos)) {
            contacts.put(part.node(), new HullAssembly.HullContact(pos, position, normal, part.marker()));
        }
    }

    private static ShipDesign retainStages(List<StageSource> sources, ShipDesign rebuilt, Map<BlockPos, BlockState> blocks,
            int stageCount, int incomingStages) {
        var current = sources.getFirst().grid();
        var owners = sources.size() == 1 ? current.owners : new Long2IntOpenHashMap(current.owners);
        owners.defaultReturnValue(-1);
        var oldNodes = new ArrayList<Node>();
        var oldFrames = new ArrayList<PartPose>();
        var cuts = new HashMap<CutFace, Integer>();
        var cutStages = new ArrayList<Integer>();
        var connections = new HashMap<PartConnection, Integer>();
        var envelopes = new HashMap<BlockPos, Integer>();
        var jointSettings = new HashMap<BlockPos, PreviousJoint>();
        for (var source : sources) {
            var old = source.grid().design;
            var frame = source.frame();
            int offset = source.stageOffset();
            int firstNode = oldNodes.size();
            if (source != sources.getFirst()) {
                source.grid().blocks.keySet().forEach(pos ->
                        owners.put(BlueprintInsertion.cell(frame, pos).asLong(), firstNode + source.grid().owner(pos)));
            }
            for (var node : old.nodes()) {
                var pose = node.part() != null && !frame.equals(PartPose.ROOT) ? node.pose().in(frame) : node.pose();
                oldNodes.add(offset == 0 && pose == node.pose() ? node : node.reframe(pose, stage -> stage + offset));
                oldFrames.add(frame);
            }
            for (var link : old.links()) {
                if (link.joint() != null) {
                    var joint = link.joint();
                    var transformed = joint.in(frame);
                    var output = JointBlock.output(source.grid().blocks().get(joint.blocks().getFirst()));
                    for (int i = 0; i < joint.blocks().size(); i++) {
                        boolean onBase = JointBlock.output(source.grid().blocks().get(joint.blocks().get(i))) == output;
                        jointSettings.put(transformed.blocks().get(i), new PreviousJoint(transformed, onBase));
                    }
                    continue;
                }
                if (link.separationStage() < 0) {
                    continue;
                }
                int stage = link.separationStage() + offset;
                var origin = old.nodes().get(link.first().node()).hullOrigin();
                for (var face : link.cutFaces()) {
                    cuts.put(transformedCut(frame, origin, face), cutStages.size());
                }
                cutStages.add(stage);
                var key = partConnection(old, link, frame);
                if (key != null) {
                    connections.put(key, stage);
                }
            }
            for (var group : HullFairings.groups(old)) {
                envelopes.put(BlueprintInsertion.cell(frame, group.id()),
                        old.links().get(group.links().getFirst()).separationStage() + offset);
            }
        }

        var nodes = new ArrayList<Node>(rebuilt.nodes().size());
        for (var node : rebuilt.nodes()) {
            int previous = overlappingNode(owners, oldNodes, node);
            if (previous >= 0) {
                var source = oldNodes.get(previous);
                node = node.withStages(node.engineStage() >= 0 && source.engineStage() >= 0 ? source.engineStage() : node.engineStage(),
                        node.parachuteStage() >= 0 && source.parachuteStage() >= 0 ? source.parachuteStage() : node.parachuteStage());
            }
            nodes.add(node);
        }
        var links = new ArrayList<Link>(rebuilt.links().size());
        var junctionFaces = new HashMap<Integer, Set<CutFace>>();
        var junctionStages = new HashMap<CutFace, Integer>();
        for (var link : rebuilt.links()) {
            if (link.joint() != null) {
                links.add(retainJointSettings(link, blocks, jointSettings));
                continue;
            }
            var origin = rebuilt.nodes().get(link.first().node()).hullOrigin();
            var matches = new Int2IntOpenHashMap();
            int match = -1;
            var junction = new HashSet<CutFace>();
            for (var face : link.cutFaces()) {
                var key = transformedCut(PartPose.ROOT, origin, face);
                if (incomingStages > 0) {
                    var next = key.block().relative(key.normal());
                    if (current.contains(key.block()) != current.contains(next)) {
                        var incomingCell = current.contains(key.block()) ? next : key.block();
                        var incomingFace = incomingCell.equals(next) ? key.normal().getOpposite() : key.normal();
                        var frame = oldFrames.get(owners.get(incomingCell.asLong()));
                        junction.add(new CutFace(BlockPos.containing(frame.localPoint(Vec3.atCenterOf(incomingCell))),
                                frame.localDirection(incomingFace)));
                    }
                }
                Integer previous = cuts.get(key);
                if (previous != null) {
                    int overlap = matches.addTo(previous.intValue(), 1) + 1;
                    if (match < 0 || overlap > matches.get(match) || overlap == matches.get(match) && previous < match) {
                        match = previous;
                    }
                }
            }
            int best = match < 0 ? -1 : cutStages.get(match);
            if (best < 0 && link.separable()) {
                best = connections.getOrDefault(partConnection(rebuilt, link, PartPose.ROOT), -1);
            }
            if (best >= 0) {
                links.add(link.withStage(best));
            } else {
                // A new junction uses the default stage, after the incoming blueprint's own actions.
                if (!junction.isEmpty()) {
                    int stage = Math.max(incomingStages, link.separationStage());
                    junction.forEach(face -> junctionStages.merge(face, stage, Math::min));
                    junctionFaces.put(links.size(), junction);
                }
                links.add(link);
            }
        }
        // Copies of the same incoming face separate together even if their distances to the command node differ.
        junctionFaces.forEach((index, faces) -> links.set(index, links.get(index).withStage(
                faces.stream().mapToInt(junctionStages::get).min().orElseThrow())));
        var staged = new ShipDesign(nodes, links, Math.max(stageCount, rebuilt.stageCount()));
        for (var fairing : HullFairings.groups(staged)) {
            int stage = envelopes.getOrDefault(fairing.id(), -1);
            if (stage >= 0) {
                fairing.links().forEach(index -> links.set(index, links.get(index).withStage(stage)));
            }
        }
        return new ShipDesign(nodes, links, staged.stageCount());
    }

    private static Link retainJointSettings(Link link, Map<BlockPos, BlockState> blocks, Map<BlockPos, PreviousJoint> previous) {
        var joint = link.joint();
        var counts = new IdentityHashMap<ShipJoint, Integer>();
        PreviousJoint best = null;
        BlockPos matchingBlock = null;
        int overlap = 0;
        for (var block : joint.blocks()) {
            var match = previous.get(block);
            if (match != null) {
                int count = counts.merge(match.joint(), 1, Integer::sum);
                if (count > overlap) {
                    best = match;
                    matchingBlock = block;
                    overlap = count;
                }
            }
        }
        if (best == null) {
            return link;
        }
        var old = best.joint();
        var output = JointBlock.output(blocks.get(joint.blocks().getFirst()));
        boolean sameBaseSide = best.onBase() == (JointBlock.output(blocks.get(matchingBlock)) == output);
        boolean sameGeometry = overlap == old.blocks().size() && overlap == joint.blocks().size()
                && joint.axis().getAxis() == old.axis().getAxis() && joint.origin().equals(old.origin());
        return link.withJoint(joint.withSettingsFrom(old, sameBaseSide, sameGeometry));
    }

    private record PreviousJoint(ShipJoint joint, boolean onBase) {}

    private static int overlappingNode(Long2IntOpenHashMap owners, List<Node> oldNodes, Node node) {
        if (node.hull() != null) {
            int[] counts = new int[oldNodes.size()];
            BlockPos origin = node.hullOrigin();
            node.hull().forEachBlock((pos, state) -> {
                int owner = owners.get(BlockPos.offset(pos.asLong(), origin.getX(), origin.getY(), origin.getZ()));
                if (owner >= 0) {
                    counts[owner]++;
                }
            });
            int best = -1;
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] > (best < 0 ? 0 : counts[best])) {
                    best = i;
                }
            }
            return best;
        }
        if (node.part() != null) {
            for (int i = 0; i < oldNodes.size(); i++) {
                var old = oldNodes.get(i);
                if (node.pose().equals(old.pose()) && node.part().equals(old.part())) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static CutFace transformedCut(PartPose frame, BlockPos origin, CutFace face) {
        var pos = BlueprintInsertion.cell(frame, origin.offset(face.block()));
        var normal = frame.rotation().rotate(face.normal());
        return normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new CutFace(pos, normal)
                : new CutFace(pos.relative(normal), normal.getOpposite());
    }

    @Nullable
    private static PartConnection partConnection(ShipDesign design, Link link, PartPose frame) {
        var first = design.nodes().get(link.first().node());
        var second = design.nodes().get(link.second().node());
        if (first.part() == null && second.part() == null) {
            return null;
        }
        var point = frame.point(first.point(link.first().anchor()));
        Direction normal = frame.rotation().rotate(first.pose().rotation().rotate(link.first().normal()));
        return normal.getAxisDirection() == Direction.AxisDirection.POSITIVE
                ? new PartConnection(point, normal, first.part() != null, second.part() != null)
                : new PartConnection(point, normal.getOpposite(), second.part() != null, first.part() != null);
    }

    private record PartConnection(Vec3 point, Direction normal, boolean firstPart, boolean secondPart) {}

    record Result(@Nullable ShipDesign design, Settings settings, List<Interstage.Option> interstages,
                  List<BlockPos> noseObstructions, @Nullable Component error, @Nullable Component warning,
                  List<CutFace> jointHighlights) {
        static Result rejected(Settings settings, Component error) {
            return new Result(null, settings, List.of(), List.of(), error, null, List.of());
        }
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }
}
