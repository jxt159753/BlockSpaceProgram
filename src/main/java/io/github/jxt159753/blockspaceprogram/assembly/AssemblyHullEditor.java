package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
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

        boolean occupied(BlockPos cell) {
            return blocks.containsKey(cell) || collision.contains(cell);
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
                if (!group.valid()) {
                    continue;
                }
                var axis = group.axis();
                var alternate = HullFairings.ejectionAxis(axis, null);
                Axis ejection = group.isEnvelope(design)
                        ? design.nodes().get(group.nodes().getFirst()).pose().rotation().rotate(Direction.SOUTH).getAxis()
                        : group.links().stream().map(design.links()::get)
                                .filter(link -> group.nodes().contains(link.first().node()) && group.nodes().contains(link.second().node()))
                                .flatMap(link -> link.cutFaces().stream()).map(face -> face.normal().getAxis()).findFirst().orElse(null);
                if (ejection == HullFairings.seam(axis, null)) {
                    seams.put(group.id(design), alternate);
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
            return new Result(ShipDesign.EMPTY, Settings.EMPTY, List.of(), List.of(), null, null);
        }
        if (removed) {
            keepConnected(blocks, anchor);
        }
        if (blocks.size() > limit) {
            return new Result(null, settings, List.of(), List.of(), message("hull_too_large", limit), null);
        }
        var parts = attachedParts(grid.design, blocks.keySet());
        var collisions = new HashSet<BlockPos>();
        for (var part : parts.design().nodes()) {
            collisions.addAll(ShipCollisionLayout.rasterize(part.part(), part.pose().origin(), part.pose().rotation()).keySet());
        }
        // Removals walk the anchor component. An addition touching the old hull preserves its connectivity.
        boolean faceConnected = removed || blocks.size() == 1 || grid.faceConnected() && grid.additionsTouchHull(edits.keySet());
        var layout = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(anchor), parts, settings.seams(),
                DimensionType.Y_SIZE, ShipDesign.MAX_ASSEMBLY_NODES, false, faceConnected, UnaryOperator.identity(),
                (marker, shell, cells, blocked) -> {
                    for (var pos : cells) {
                        if (collisions.contains(pos) || !pos.equals(marker) && blocks.containsKey(pos)) {
                            blocked.add(pos);
                        }
                    }
                });
        if (layout.design() == null) {
            return new Result(null, settings, List.of(), List.of(), layout.error(), null);
        }
        var staged = retainStages(grid, layout.design());
        var preview = layout.withInterstages(staged, settings.disabledInterstages());
        boolean envelopeLimit = layout.error() != null && layout.error().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("assembly.blockspaceprogram.hull_envelope_node_limit");
        if (preview.statuses().containsValue(Interstage.Status.NODE_LIMIT) || envelopeLimit
                || layout.error() != null && preview.design().nodes().size() >= ShipDesign.MAX_ASSEMBLY_NODES) {
            return new Result(null, settings, List.of(), List.of(), message("hull_node_limit", ShipDesign.MAX_ASSEMBLY_NODES), null);
        }
        var disabled = new HashSet<BlockPos>();
        for (var option : layout.interstages()) {
            if (settings.disabledInterstages().contains(option.id())) {
                disabled.add(option.id());
            }
        }
        var applied = new Settings(anchor, layout.seams(), disabled);
        return new Result(preview.design(), applied, layout.interstages(), layout.noseObstructions(),
                layout.error(), layout.noseWarning());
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

    private static HullAssembly.AttachedParts attachedParts(ShipDesign design, Set<BlockPos> blocks) {
        var contacts = new LinkedHashMap<Integer, HullAssembly.HullContact>();
        var internal = new ArrayList<Link>();
        var parts = new LinkedHashSet<Integer>();
        for (var link : design.links()) {
            var first = design.nodes().get(link.first().node());
            var second = design.nodes().get(link.second().node());
            if (first.part() != null && second.part() != null) {
                internal.add(link);
            } else if (first.hull() != null && second.part() != null) {
                attach(contacts, blocks, first, link.first(), link.second());
            } else if (second.hull() != null && first.part() != null) {
                attach(contacts, blocks, second, link.second(), link.first());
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
        var remapped = new LinkedHashMap<Integer, HullAssembly.HullContact>();
        contacts.forEach((index, contact) -> remapped.put(indices[index], contact));
        return new HullAssembly.AttachedParts(new ShipDesign(members.stream().map(design.nodes()::get).toList(),
                ShipDesign.remapLinks(internal, indices, Set.of()), design.stageCount()), remapped);
    }

    private static void attach(Map<Integer, HullAssembly.HullContact> contacts, Set<BlockPos> blocks,
            Node hull, ShipDesign.Endpoint side, ShipDesign.Endpoint part) {
        Vec3 position = hull.point(side.anchor());
        var pos = BlockPos.containing(position.relative(side.normal(), -0.5));
        if (blocks.contains(pos)) {
            contacts.put(part.node(), new HullAssembly.HullContact(pos, position, side.normal(), part.marker()));
        }
    }

    private static ShipDesign retainStages(Grid before, ShipDesign rebuilt) {
        var old = before.design;
        var nodes = new ArrayList<Node>(rebuilt.nodes().size());
        for (var node : rebuilt.nodes()) {
            int previous = overlappingNode(before, node);
            if (previous >= 0) {
                var source = old.nodes().get(previous);
                node = node.withStages(node.engineStage() >= 0 && source.engineStage() >= 0 ? source.engineStage() : node.engineStage(),
                        node.parachuteStage() >= 0 && source.parachuteStage() >= 0 ? source.parachuteStage() : node.parachuteStage());
            }
            nodes.add(node);
        }
        var cuts = new HashMap<CutFace, Integer>();
        var connections = new HashMap<PartConnection, Integer>();
        for (int i = 0; i < old.links().size(); i++) {
            var link = old.links().get(i);
            if (link.separationStage() < 0) {
                continue;
            }
            var origin = old.nodes().get(link.first().node()).hullOrigin();
            for (var face : link.cutFaces()) {
                cuts.put(canonical(origin.offset(face.block()), face.normal()), i);
            }
            var key = partConnection(old, link);
            if (key != null) {
                connections.put(key, link.separationStage());
            }
        }

        var links = new ArrayList<Link>(rebuilt.links().size());
        for (var link : rebuilt.links()) {
            var origin = rebuilt.nodes().get(link.first().node()).hullOrigin();
            var matches = new Int2IntOpenHashMap();
            int match = -1;
            for (var face : link.cutFaces()) {
                Integer previous = cuts.get(canonical(origin.offset(face.block()), face.normal()));
                if (previous != null) {
                    int overlap = matches.addTo(previous.intValue(), 1) + 1;
                    if (match < 0 || overlap > matches.get(match) || overlap == matches.get(match) && previous < match) {
                        match = previous;
                    }
                }
            }
            int best = match < 0 ? -1 : old.links().get(match).separationStage();
            if (best < 0 && link.separable()) {
                best = connections.getOrDefault(partConnection(rebuilt, link), -1);
            }
            links.add(best < 0 ? link : link.withStage(best));
        }
        var staged = new ShipDesign(nodes, links, Math.max(old.stageCount(), rebuilt.stageCount()));
        for (var fairing : HullFairings.groups(staged)) {
            if (fairing.valid()) {
                var reference = fairing.links().stream().filter(i -> links.get(i) != rebuilt.links().get(i)).findFirst();
                if (reference.isPresent()) {
                    int stage = links.get(reference.get()).separationStage();
                    fairing.links().forEach(index -> links.set(index, links.get(index).withStage(stage)));
                }
            }
        }
        return new ShipDesign(nodes, links, staged.stageCount());
    }

    private static int overlappingNode(Grid before, Node node) {
        if (node.hull() != null) {
            int[] counts = new int[before.design.nodes().size()];
            BlockPos origin = node.hullOrigin();
            node.hull().forEachBlock((pos, state) -> {
                int owner = before.owners.get(BlockPos.offset(pos.asLong(), origin.getX(), origin.getY(), origin.getZ()));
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
            for (int i = 0; i < before.design.nodes().size(); i++) {
                var old = before.design.nodes().get(i);
                if (node.pose().equals(old.pose()) && node.part().equals(old.part())) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static CutFace canonical(BlockPos pos, Direction normal) {
        return normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? new CutFace(pos, normal)
                : new CutFace(pos.relative(normal), normal.getOpposite());
    }

    @Nullable
    private static PartConnection partConnection(ShipDesign design, Link link) {
        var first = design.nodes().get(link.first().node());
        var second = design.nodes().get(link.second().node());
        if (first.part() == null && second.part() == null) {
            return null;
        }
        var point = first.point(link.first().anchor());
        Direction normal = first.pose().rotation().rotate(link.first().normal());
        return normal.getAxisDirection() == Direction.AxisDirection.POSITIVE
                ? new PartConnection(point, normal, first.part() != null, second.part() != null)
                : new PartConnection(point, normal.getOpposite(), second.part() != null, first.part() != null);
    }

    private record PartConnection(Vec3 point, Direction normal, boolean firstPart, boolean secondPart) {}

    record Result(@Nullable ShipDesign design, Settings settings, List<Interstage.Option> interstages,
                  List<BlockPos> noseObstructions, @Nullable Component error, @Nullable Component warning) {}

    private static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }
}
