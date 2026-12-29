package io.github.jxt159753.blockspaceprogram.assembly;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.ModularEngines;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class AssemblyHullEditor {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Direction[] SIDES = Direction.values();
    private static final Rotation[] SPINS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180,
            Rotation.COUNTERCLOCKWISE_90};

    private AssemblyHullEditor() {}

    /**
     * A live edit cannot move the origin, renumber nodes, or regenerate joins as a table edit can.
     * Reuse the table capture on just that region, preserving every other node and its stage numbers.
     * Both the authority and the delta receiver use positions relative to the edited node.
     */
    static @Nullable ShipDesign editFlightNode(ShipDesign design, int index, Map<BlockPos, BlockState> changes) {
        var before = design.nodes().get(index);
        var structure = HashMap.<BlockPos, BlockState>newHashMap(before.hull().size() + changes.size());
        before.hull().forEachBlock(structure::put);
        var markers = markerFits(structure);
        boolean removing = false;
        for (var entry : changes.entrySet()) {
            if (entry.getValue().isAir()) {
                if (structure.remove(entry.getKey()) == null) return null;
                removing = true;
            } else if (structure.putIfAbsent(entry.getKey(), entry.getValue()) != null) {
                return null;
            }
        }
        if (structure.isEmpty() || !markers.isEmpty() && !markers.equals(markerFits(structure))
                || intersectsShell(design, before.hullOrigin(), changes)) return null;
        // Existing separator or joint markers can create new cut planes even when the edit is ordinary stone.
        if (structure.values().stream().anyMatch(state -> HullAssembly.cutNormal(state) != null)) {
            var partition = HullAssembly.split(structure);
            if (partition.regions().size() != 1 || partition.jointProblem() != null) return null;
        } else if (removing) {
            var cells = HashSet.<OrbitalEditRules.Cell>newHashSet(structure.size());
            structure.keySet().forEach(pos -> cells.add(new OrbitalEditRules.Cell(pos.getX(), pos.getY(), pos.getZ())));
            if (!OrbitalEditRules.connected(cells)) return null;
        }

        var diagnostics = new ArrayList<AssemblyDiagnostic>();
        HullRegion hull;
        try {
            hull = HullRegion.capture(structure, BlockPos.ZERO, Vec3.atCenterOf(before.hull().firstBlock()), diagnostics);
        } catch (ModularEngines.SharedNozzle | ModularEngines.InvalidChamberSquare | IllegalStateException error) {
            return null;
        }
        if (AssemblyDiagnostic.firstError(diagnostics) != null) return null;
        var updated = design.replaceHull(index, before.withHull(hull));
        if (!updated.isValidLayout() || design.hasCommandNode() && !updated.hasCommandNode()
                || !MarkerShellAssembly.obstructionDiagnostics(updated).isEmpty()) return null;
        return updated;
    }

    // A marker's support is an ordinary block. Refitting to a different axis or diameter would
    // also edit its separate shell node, which is outside the scope of this batch.
    private static Map<BlockPos, NoseConeLayout.Fit> markerFits(Map<BlockPos, BlockState> blocks) {
        var markers = new HashSet<BlockPos>();
        blocks.forEach((pos, state) -> {
            if (ShellMarkerBlock.isMarker(state)) markers.add(pos);
        });
        if (markers.isEmpty()) return Map.of();
        var fits = new HashMap<BlockPos, NoseConeLayout.Fit>();
        MarkerShellAssembly.fit(blocks, markers, HullAssembly.markerCuts(blocks))
                .forEach((pos, match) -> fits.put(pos, match.fit()));
        return fits;
    }

    /** Hollow shells have no Sable cells. Test each added cube in the shell's own frame. */
    private static boolean intersectsShell(ShipDesign design, BlockPos origin, Map<BlockPos, BlockState> changes) {
        for (var node : design.nodes()) {
            var shell = node.shell();
            if (shell == null || shell.kind() != ShellMaterial.Kind.INTERSTAGE && shell.kind() != ShellMaterial.Kind.FAIRING) {
                continue;
            }
            var profile = shell.geometry();
            var bounds = node.bounds();
            for (var entry : changes.entrySet()) {
                var pos = origin.offset(entry.getKey());
                if (entry.getValue().isAir() || !bounds.intersects(new AABB(pos))) continue;
                var center = node.pose().localPoint(Vec3.atCenterOf(pos));
                var rings = profile.rings();
                double low = Math.max(center.y - 0.5, rings.getFirst().y());
                double high = Math.min(center.y + 0.5, rings.getLast().y());
                if (low >= high) continue;
                double bottom = profile.radiusAt(low), top = profile.radiusAt(high);
                double min = Math.min(bottom, top), max = Math.max(bottom, top);
                for (var ring : rings) {
                    if (ring.y() < low || ring.y() > high) continue;
                    min = Math.min(min, ring.radius());
                    max = Math.max(max, ring.radius());
                }
                if (OrbitalEditRules.intersectsWall(center.x, center.z, min, max)) return true;
            }
        }
        return false;
    }

    public enum Operation { PLACE, REPLACE, REMOVE, ROTATE, SHAPE, PAINT, EXTRUDE, FUNCTION }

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
                case REMOVE -> {
                    if (state == null) {
                        yield Plan.rejected("hull_edit_target");
                    }
                    var other = matchingHalf(target, state);
                    yield new Plan(other == null ? Map.of(target, AIR) : Map.of(target, AIR, other, AIR), null);
                }
                case ROTATE -> {
                    if (state == null) {
                        yield Plan.rejected("hull_edit_target");
                    }
                    var result = ShipWrenchRotation.plan(blocks, target, state, request.scope(), limit, request.direction());
                    yield new Plan(result.changes(), result.error());
                }
                case SHAPE, PAINT, FUNCTION -> editSelection(request, state, limit);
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

        @Nullable
        private BlockPos matchingHalf(BlockPos pos, BlockState state) {
            var half = HullRegion.doubleHalf(state);
            if (half == null) return null;
            var neighbor = pos.relative(half.getDirectionToOther());
            var other = blocks.get(neighbor);
            // A legacy half may be next to an unrelated block. Never replace that block implicitly.
            return other != null && other.is(state.getBlock()) && HullRegion.doubleHalf(other) == half.getOtherHalf()
                    ? neighbor : null;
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
                boolean fits = addCopy(candidates, copy, oriented == null ? state.rotate(spin) : oriented, replace,
                        !empty && request.face() == Direction.DOWN);
                if (error != null) {
                    continue;
                }
                if (position.distanceToSqr(Vec3.atCenterOf(copy)) > 1e-10) {
                    error = message("hull_edit_symmetry_grid");
                } else if (state.getBlock() instanceof HeatShieldBlock
                        && (request.face() != Direction.DOWN
                        || !ShellMarkerBlock.canAttachTo(EmptyBlockGetter.INSTANCE, copy.above(), blocks.get(copy.above())))) {
                    error = Component.translatable("heat_shields.blockspaceprogram.no_support");
                } else if (!fits) {
                    error = message("hull_edit_occupied");
                } else if (!empty && !blocks.containsKey(replace ? copy : copy.relative(spin.rotate(request.face()).getOpposite()))) {
                    error = message("hull_edit_symmetry_support");
                }
            }
            int total = blocks.size();
            for (var edit : candidates.entrySet()) {
                var pos = edit.getKey();
                if (error == null && !BlockPos.of(pos.asLong()).equals(pos)) {
                    error = message("insert_out_of_grid");
                }
                if (edit.getValue().isAir()) total--;
                else if (!contains(pos)) total++;
            }
            if (error == null && total > blocks.size() && total > limit) {
                error = message("hull_too_large", limit);
            }
            return new Plan(candidates, error);
        }

        // Keep blocked cells in the preview. The server applies all copies together or none of them.
        private boolean addCopy(Map<BlockPos, BlockState> candidates, BlockPos pos, BlockState placed, boolean replace,
                boolean down) {
            var old = replace ? blocks.get(pos) : null;
            var other = old == null ? null : matchingHalf(pos, old);
            boolean fits = replace ? !collision.contains(pos) : !occupied(pos);
            if (HullRegion.doubleHalf(placed) != null) {
                var half = old == null ? null : HullRegion.doubleHalf(old);
                if (half == null) {
                    half = !replace && down ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER;
                }
                placed = placed.setValue(DOUBLE_BLOCK_HALF, half);
                var neighbor = pos.relative(half.getDirectionToOther());
                var paired = placed.setValue(DOUBLE_BLOCK_HALF, half.getOtherHalf());
                fits &= neighbor.equals(other) || !occupied(neighbor);
                fits &= candidates.putIfAbsent(neighbor, paired) == null;
            } else if (other != null) {
                candidates.put(other, AIR);
            }
            return candidates.putIfAbsent(pos, placed) == null && fits;
        }

        private Plan editSelection(Request request, @Nullable BlockState state, int limit) {
            if (request.operation() == Operation.FUNCTION && (state == null || !(state.getBlock() instanceof DockingInterfaceBlock))) {
                return Plan.rejected("hull_edit_function");
            }
            boolean shape = request.operation() == Operation.SHAPE;
            if (state == null || !(state.getBlock() instanceof ConnectedHullBlock)
                    && !(shape ? state.hasProperty(NoseConeBlock.STYLE) : NoseConeBlock.isVisibleNose(state))) {
                return Plan.rejected("hull_edit_appearance");
            }
            var target = request.target();
            var selected = state.getBlock() instanceof ConnectedHullBlock hull
                    ? hull.collect(pos -> blocks.getOrDefault(pos, AIR), target, state, request.scope(), limit)
                    : new ConnectedHullBlock.Selection(Map.of(target, state), null);
            if (selected.error() != null) {
                return new Plan(Map.of(), selected.error());
            }
            if (request.operation() == Operation.FUNCTION) {
                return new Plan(DockingInterfaceBlock.switchFunction(selected.blocks(), target), null);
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

        Set<BlockPos> partCollisionCells() {
            return collision;
        }

        boolean insertionOccupied(BlockPos cell) {
            return contains(cell) || insertionCollisionCells().contains(cell);
        }

        Set<BlockPos> insertionCollisionCells() {
            if (insertionCollisions == null) {
                insertionCollisions = new HashSet<>(collision);
                design.nodes().stream().filter(MarkerShellAssembly::hasCells)
                        .forEach(node -> insertionCollisions.addAll(MarkerShellAssembly.cells(node)));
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
        if (anchor != null && edits.get(anchor) == AIR && grid.contains(anchor)) {
            // Replacing the other half of an anchored door with a single block keeps that block as the anchor.
            var other = grid.matchingHalf(anchor, grid.blocks.get(anchor));
            if (other != null && !edits.getOrDefault(other, AIR).isAir()) {
                anchor = other;
            }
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
            return new Result(ShipDesign.EMPTY, Settings.EMPTY, List.of(), List.of());
        }
        // A removal may leave hull regions linked only through parts.
        boolean faceConnected = blocks.size() == 1 || (removed ? grid.design.partCount() == 0
                : grid.faceConnected() && grid.additionsTouchHull(edits.keySet()));
        return rebuild(blocks, new Settings(anchor, settings.seams(), settings.disabledInterstages()),
                List.of(new StageSource(grid, PartPose.ROOT, 0)), 0, grid.design.stageCount(), Set.of(), limit, faceConnected,
                removed);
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
                current.faceConnected() && incoming.faceConnected(), false);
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
            int incomingStages, int stages, Set<CutFace> disabledCuts, int limit, boolean faceConnected, boolean removed) {
        var parts = attachedParts(sources, blocks, removed ? settings.anchor() : null);
        if (blocks.size() > limit) {
            return Result.rejected(settings, message("hull_too_large", limit));
        }
        var layout = buildLayout(blocks, Vec3.atCenterOf(settings.anchor()), parts, settings.seams(), false, faceConnected);
        if (layout.design() == null) {
            return Result.rejected(settings, layout.diagnostics());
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
        if (preview.statuses().containsValue(Interstage.Status.NODE_LIMIT) && layout.error() == null) {
            return Result.rejected(settings, message("hull_node_limit", ShipDesign.MAX_ASSEMBLY_NODES));
        }
        var applied = new Settings(settings.anchor(), layout.seams(), disabled);
        var design = layout.error() == null ? preview.design() : MarkerShellAssembly.withUnsupportedPreviews(preview.design(), blocks);
        return new Result(design, applied, layout.interstages(), layout.diagnostics());
    }

    static List<AssemblyDiagnostic> diagnose(Grid grid, Settings settings) {
        if (!grid.design().hasHull()) {
            return List.of();
        }
        var applied = settings.anchor() == null ? Settings.fromBlueprint(grid) : settings;
        return rebuild(grid.blocks(), applied, List.of(new StageSource(grid, PartPose.ROOT, 0)),
                0, grid.design().stageCount(), Set.of(), Integer.MAX_VALUE, grid.faceConnected(), false).diagnostics();
    }

    private static void keepConnected(Map<BlockPos, BlockState> blocks, BlockPos anchor, BlockGetter view,
            List<List<Integer>> groups, Map<Integer, List<HullAssembly.HullContact>> contacts) {
        var throughParts = new HashMap<BlockPos, List<List<BlockPos>>>();
        for (var group : groups) {
            var faces = group.stream().flatMap(node -> contacts.getOrDefault(node, List.of()).stream())
                    .filter(face -> face.marker() < 0 && HullAssembly.fullHullFace(view, blocks.get(face.block()), face))
                    .map(HullAssembly.HullContact::block).distinct().toList();
            for (var face : faces) {
                throughParts.computeIfAbsent(face, key -> new ArrayList<>()).add(faces);
            }
        }
        var expanded = new HashSet<List<BlockPos>>();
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
            for (var faces : throughParts.getOrDefault(pos, List.of())) {
                if (expanded.add(faces)) {
                    for (var next : faces) {
                        if (connected.add(next)) {
                            pending.addLast(next);
                        }
                    }
                }
            }
        }
        blocks.keySet().retainAll(connected);
    }

    static HullAssembly.AttachedParts stackParts(Grid lower, PartPose lowerFrame, Grid upper, PartPose upperFrame,
            Map<BlockPos, BlockState> blocks) {
        return attachedParts(List.of(new StageSource(lower, lowerFrame, 0), new StageSource(upper, upperFrame, 0)), blocks, null);
    }

    static HullAssembly.Layout buildLayout(Map<BlockPos, BlockState> blocks, Vec3 selection,
            HullAssembly.AttachedParts parts, Map<BlockPos, Axis> seams, boolean requireCommand, boolean faceConnected) {
        var collisions = new HashSet<BlockPos>();
        for (var part : parts.design().nodes()) {
            collisions.addAll(ShipCollisionLayout.rasterize(part.part(), part.pose().origin(), part.pose().rotation()).keySet());
        }
        return HullAssembly.build(blocks, BlockPos.ZERO, selection, parts, seams,
                DimensionType.Y_SIZE, requireCommand ? ShipDesign.MAX_HULL_NODES : ShipDesign.MAX_ASSEMBLY_NODES,
                requireCommand, faceConnected,
                (marker, shell, cells, blocked) -> {
                    for (var pos : cells) {
                        if (collisions.contains(pos) || !pos.equals(marker) && blocks.containsKey(pos)) {
                            blocked.add(pos);
                        }
                    }
                });
    }

    private record StageSource(Grid grid, PartPose frame, int stageOffset) {}

    private static HullAssembly.AttachedParts attachedParts(List<StageSource> sources, Map<BlockPos, BlockState> blocks,
            @Nullable BlockPos anchor) {
        var nodes = new ArrayList<Node>();
        var links = new ArrayList<Link>();
        var contacts = new LinkedHashMap<Integer, List<HullAssembly.HullContact>>();
        var view = new HullAssembly.HullBlockView(blocks::get);
        for (var source : sources) {
            appendAttachedParts(source, blocks, view, nodes, links, contacts);
        }
        var groups = ShipDesign.components(nodes.size(), links, Set.of(), -1);
        if (anchor != null) {
            keepConnected(blocks, anchor, view, groups, contacts);
            contacts.values().forEach(faces -> faces.removeIf(face -> !blocks.containsKey(face.block())));
        }
        var kept = new BitSet(nodes.size());
        for (var group : groups) {
            if (group.stream().anyMatch(index -> !contacts.getOrDefault(index, List.of()).isEmpty())) {
                group.forEach(kept::set);
            }
        }
        var members = kept.stream().boxed().toList();
        int[] indices = ShipDesign.indices(nodes.size(), members);
        var attachments = new LinkedHashMap<Integer, List<HullAssembly.HullContact>>();
        for (int index : members) {
            attachments.put(indices[index], contacts.getOrDefault(index, List.of()));
        }
        return new HullAssembly.AttachedParts(new ShipDesign(members.stream().map(nodes::get).toList(),
                ShipDesign.remapLinks(links, indices, Set.of()), 1), attachments);
    }

    private static void appendAttachedParts(StageSource source, Map<BlockPos, BlockState> blocks, BlockGetter view, List<Node> nodes,
            List<Link> links, Map<Integer, List<HullAssembly.HullContact>> contacts) {
        var design = source.grid().design;
        var frame = source.frame();
        var internal = design.links().stream().filter(link -> design.nodes().get(link.first().node()).part() != null
                && design.nodes().get(link.second().node()).part() != null).toList();
        int[] indices = new int[design.nodes().size()];
        Arrays.fill(indices, -1);
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (node.part() == null) {
                continue;
            }
            var placed = frame.equals(PartPose.ROOT) ? node : node.reframe(node.pose().in(frame), stage -> stage);
            indices[index] = nodes.size();
            nodes.add(placed);
            var faces = HullAssembly.hullContacts(placed, BlockPos.ZERO, internal, index);
            faces.removeIf(face -> !HullAssembly.fullHullFace(view, blocks.get(face.block()), face));
            contacts.put(indices[index], faces);
        }
        links.addAll(ShipDesign.remapLinks(internal, indices, Set.of()));
        for (var link : design.links().reversed()) {
            var first = design.nodes().get(link.first().node());
            var second = design.nodes().get(link.second().node());
            if (first.hull() != null && second.part() != null) {
                retainContact(contacts.get(indices[link.second().node()]), blocks, frame, first,
                        link.first(), link.second(), link.separable());
            } else if (second.hull() != null && first.part() != null) {
                retainContact(contacts.get(indices[link.first().node()]), blocks, frame, second,
                        link.second(), link.first(), link.separable());
            }
        }
    }

    private static void retainContact(List<HullAssembly.HullContact> contacts, Map<BlockPos, BlockState> blocks,
            PartPose frame, Node hull, Endpoint side, Endpoint part, boolean separable) {
        // An explicitly placed part can have an existing attachment to a partial hull block.
        Vec3 position = frame.point(hull.point(side.anchor()));
        var normal = frame.rotation().rotate(side.normal());
        var pos = BlockPos.containing(position.relative(normal, -0.5));
        var state = blocks.get(pos);
        if (state != null && (!separable || part.marker() >= 0 || ShipPlacement.markedHullFace(state, normal))) {
            contacts.addFirst(new HullAssembly.HullContact(pos, position, normal, part.marker()));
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
                if (node.isCommandNode()) {
                    var cell = node.commandCell();
                    int command = cell == null ? previous : owners.get(cell.asLong());
                    if (command >= 0) node = node.withRecovery(oldNodes.get(command).recovery());
                }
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
        boolean carriage = blocks.get(matchingBlock).getBlock() instanceof JointBlock.Carriage;
        return link.withJoint(joint.withSettingsFrom(old, sameBaseSide, sameGeometry, carriage));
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
                  List<AssemblyDiagnostic> diagnostics) {
        static Result rejected(Settings settings, Component error) {
            return rejected(settings, List.of(AssemblyDiagnostic.error(error)));
        }

        static Result rejected(Settings settings, List<AssemblyDiagnostic> diagnostics) {
            return new Result(null, settings, List.of(), diagnostics);
        }

        @Nullable Component error() {
            return AssemblyDiagnostic.firstError(diagnostics);
        }
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("assembly.blockspaceprogram." + key, args);
    }
}
