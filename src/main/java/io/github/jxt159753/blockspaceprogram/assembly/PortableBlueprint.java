package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.HiddenHullBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartTemplate;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** Only construction inputs cross the trust boundary. Rebuild derived data on the receiving server. */
final class PortableBlueprint {
    static final class Problem extends IllegalArgumentException {
        final Component message;

        Problem(String key, Object... args) {
            message = Component.translatable("assembly.blockspaceprogram.share_" + key, args);
        }

        Problem(Component message) {
            this.message = message;
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new Problem("invalid");
    }

    private static <T> Tag encode(Codec<T> codec, T value) {
        return codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
    }

    private static <T> T decode(Codec<T> codec, Tag tag) {
        return codec.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static String template(Part part, int index) {
        var ids = PartTemplate.current().entrySet().stream().filter(entry -> entry.getValue().equals(part))
                .map(Map.Entry::getKey).limit(2).toList();
        if (ids.size() != 1) throw new Problem("ambiguous", index + 1);
        return ids.getFirst().toString();
    }

    static CompoundTag export(ShipDesign design) {
        require(design.isSaveableBlueprint());
        var root = new CompoundTag();
        root.putInt("stages", design.stageCount());
        var nodes = new ListTag();
        var palette = new LinkedHashMap<BlockState, Integer>();
        for (var node : design.nodes()) {
            var tag = new CompoundTag();
            tag.putInt("engine", node.engineStage());
            tag.putInt("parachute", node.parachuteStage());
            if (node.recovery().enabled()) tag.put("recovery", encode(RecoveryPlan.CODEC, node.recovery()));
            if (node.hull() != null) {
                var cells = new long[node.hull().size()];
                var states = new int[cells.length];
                int[] cursor = {0};
                node.hull().forEachBlock((pos, state) -> {
                    int i = cursor[0]++;
                    cells[i] = node.hullOrigin().offset(pos).asLong();
                    states[i] = palette.computeIfAbsent(state, ignored -> palette.size());
                });
                tag.putLongArray("cells", cells);
                tag.putIntArray("states", states);
            } else {
                tag.put("pose", encode(PartPose.CODEC, node.pose()));
                if (node.shell() != null) {
                    tag.putString("shell", node.shell().kind().name());
                } else if (node.part().proceduralTank().isPresent()) {
                    tag.put("tank", encode(ProceduralTank.CODEC, node.part().proceduralTank().orElseThrow()));
                } else {
                    tag.putString("template", template(node.part(), nodes.size()));
                }
            }
            nodes.add(tag);
        }
        root.put("nodes", nodes);
        var colors = new ListTag();
        for (var state : palette.keySet()) {
            checkState(state);
            colors.add(encode(BlockState.CODEC, state));
        }
        root.put("palette", colors);
        if (design.hasHull()) {
            var settings = AssemblyHullEditor.Settings.fromBlueprint(new AssemblyHullEditor.Grid(design));
            root.putLong("anchor", settings.anchor().asLong());
            root.putLongArray("disabled", settings.disabledInterstages().stream().mapToLong(BlockPos::asLong).toArray());
            var seams = new CompoundTag();
            settings.seams().forEach((pos, axis) -> seams.putString(Long.toString(pos.asLong()), axis.name()));
            root.put("seams", seams);
        }
        var links = new ListTag();
        for (var link : design.links()) {
            var tag = new CompoundTag();
            int a = link.first().node();
            int b = link.second().node();
            var first = design.nodes().get(a);
            var second = design.nodes().get(b);
            tag.putInt("a", a);
            tag.putInt("b", b);
            tag.putInt("stage", link.separationStage());
            if (first.part() != null && second.part() != null) {
                tag.put("connection", encode(Link.CODEC, link));
            } else if (first.part() != null || second.part() != null) {
                var side = first.part() == null ? link.first() : link.second();
                var attached = first.part() == null ? link.second() : link.first();
                var point = design.nodes().get(side.node()).point(side.anchor());
                tag.putLong("cell", BlockPos.containing(point.relative(side.normal(), -0.5)).asLong());
                tag.putString("normal", side.normal().name());
                tag.putInt("marker", attached.marker());
            } else if (link.joint() != null) {
                var joint = link.joint();
                tag.putDouble("target", joint.target());
                tag.putDouble("speed", joint.speed());
                tag.putDouble("rpm", joint.spinRpm());
                tag.putInt("group", joint.controlGroup());
            }
            links.add(tag);
        }
        root.put("links", links);
        return root;
    }

    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> owners = new HashMap<>();
    private final List<Node> parts = new ArrayList<>();
    private final Map<Integer, Integer> partIndices = new HashMap<>();
    private final Map<Integer, List<HullAssembly.HullContact>> contacts = new LinkedHashMap<>();
    private final List<Link> internal = new ArrayList<>();
    private final Map<Integer, CompoundTag> edges = new HashMap<>();
    private final ListTag nodes;
    private final int stages;

    static ShipDesign restore(CompoundTag root, int limit) {
        var blueprint = new PortableBlueprint(root, limit);
        var design = blueprint.build(root);
        require(design.isSaveableBlueprint() && design.links().stream().noneMatch(Link::docking));
        return RecoveryPlan.fit(design);
    }

    private PortableBlueprint(CompoundTag root, int limit) {
        stages = root.getInt("stages");
        nodes = root.getList("nodes", Tag.TAG_COMPOUND);
        require(stages > 0 && stages <= ShipDesign.MAX_STAGES && !nodes.isEmpty()
                && nodes.size() <= ShipDesign.MAX_ASSEMBLY_NODES);
        var palette = root.getList("palette", Tag.TAG_COMPOUND);
        require(palette.size() <= limit);
        var states = new ArrayList<BlockState>();
        for (int i = 0; i < palette.size(); i++) {
            var entry = palette.getCompound(i);
            var id = entry.getString("Name");
            if (id.length() > 256 || !BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(id))) {
                throw new Problem("missing", id.substring(0, Math.min(256, id.length())));
            }
            var state = decode(BlockState.CODEC, entry);
            require(encode(BlockState.CODEC, state).equals(entry));
            checkState(state);
            states.add(state);
        }
        for (int i = 0; i < nodes.size(); i++) {
            var tag = nodes.getCompound(i);
            if (tag.contains("cells")) {
                var cells = tag.getLongArray("cells");
                var indices = tag.getIntArray("states");
                require(cells.length != 0 && cells.length == indices.length && cells.length <= limit - blocks.size());
                for (int j = 0; j < cells.length; j++) {
                    var pos = BlockPos.of(cells[j]);
                    require(inRange(pos, 32768) && owners.put(pos, i) == null);
                    blocks.put(pos, states.get(indices[j]));
                }
            } else if (!tag.contains("shell")) {
                require(parts.size() < ShipDesign.MAX_PARTS);
                var pose = decode(PartPose.CODEC, tag.get("pose"));
                require(inRange(pose.origin(), 4 * 32768));
                Part part;
                if (tag.contains("tank")) {
                    part = decode(ProceduralTank.CODEC, tag.get("tank")).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
                } else {
                    var id = tag.getString("template");
                    require(id.length() <= 256);
                    part = PartTemplate.find(ResourceLocation.parse(id)).orElseThrow(() -> new Problem("missing", id));
                }
                partIndices.put(i, parts.size());
                parts.add(Node.placed(part, pose));
            }
        }
        var links = root.getList("links", Tag.TAG_COMPOUND);
        require(links.size() <= ShipDesign.MAX_ASSEMBLY_NODE_LINKS);
        for (int i = 0; i < links.size(); i++) readLink(links.getCompound(i));
    }

    private static void checkState(BlockState state) {
        require(!HullAssembly.isBoundary(state) && HullBlock.canCapture(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, state)
                && !(state.getBlock() instanceof HiddenHullBlock hidden && hidden.isHiddenState(state)));
        // Other mods may encode stored resources in ordinary block properties.
        var defaults = state.getBlock().defaultBlockState();
        for (var property : state.getProperties()) {
            var value = state.getValue(property);
            if (value.equals(defaults.getValue(property)) || value instanceof Direction || value instanceof Direction.Axis
                    || property == BlockStateProperties.DOUBLE_BLOCK_HALF || property == BlockStateProperties.HALF
                    || property == BlockStateProperties.SLAB_TYPE || property == BlockStateProperties.STAIRS_SHAPE
                    || property == ConnectedHullBlock.COLOR || property == ConnectedHullBlock.SHAPE
                    || property == ConnectedHullBlock.SMOOTH_SHAPE || property == DockingInterfaceBlock.MODE
                    || property == DockingInterfaceBlock.PROFILE || property == NoseConeBlock.STYLE) continue;
            throw new Problem("state", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), property.getName());
        }
    }

    private static boolean inRange(BlockPos pos, int bound) {
        return Math.abs((long) pos.getX()) <= bound && Math.abs((long) pos.getY()) <= bound
                && Math.abs((long) pos.getZ()) <= bound;
    }

    private static int pair(int a, int b) {
        return Math.min(a, b) * ShipDesign.MAX_ASSEMBLY_NODES + Math.max(a, b);
    }

    private void readLink(CompoundTag tag) {
        int a = tag.getInt("a");
        int b = tag.getInt("b");
        require(a >= 0 && b >= 0 && a < nodes.size() && b < nodes.size() && a != b
                && edges.put(pair(a, b), tag) == null);
        if (partIndices.containsKey(a) && partIndices.containsKey(b)) {
            var raw = tag.getCompound("connection");
            require(!raw.contains("joint") && !raw.contains("cut_faces"));
            var link = decode(Link.CODEC, raw).withNodes(partIndices.get(a), partIndices.get(b));
            require(!link.docking() && ShipPlacement.validLink(parts, link));
            internal.add(link);
        } else if (partIndices.containsKey(a) || partIndices.containsKey(b)) {
            boolean first = partIndices.containsKey(a);
            int index = partIndices.get(first ? a : b);
            var cell = BlockPos.of(tag.getLong("cell"));
            require(owners.getOrDefault(cell, -1) == (first ? b : a));
            var face = HullAssembly.HullContact.match(parts.get(index), cell, BlockPos.ZERO,
                    Direction.valueOf(tag.getString("normal")), tag.getInt("marker"));
            require(face != null);
            contacts.computeIfAbsent(index, ignored -> new ArrayList<>()).add(face);
        }
    }

    private ShipDesign build(CompoundTag root) {
        var design = new ShipDesign(parts, internal, stages);
        if (!blocks.isEmpty()) {
            var anchor = BlockPos.of(root.getLong("anchor"));
            require(blocks.containsKey(anchor));
            var seams = new HashMap<BlockPos, Direction.Axis>();
            var saved = root.getCompound("seams");
            require(saved.size() <= nodes.size());
            for (var key : saved.getAllKeys()) {
                seams.put(BlockPos.of(Long.parseLong(key)), Direction.Axis.valueOf(saved.getString(key)));
            }
            var disabled = new HashSet<BlockPos>();
            var ids = root.getLongArray("disabled");
            require(ids.length <= ShipDesign.MAX_ASSEMBLY_NODE_LINKS);
            for (long id : ids) disabled.add(BlockPos.of(id));
            var layout = AssemblyHullEditor.buildLayout(blocks, Vec3.atCenterOf(anchor),
                    new HullAssembly.AttachedParts(design, contacts), seams, false, false);
            if (layout.error() != null) throw new Problem(layout.error());
            require(layout.design() != null && layout.seams().equals(seams));
            design = layout.withInterstages(layout.design(), disabled).design();
        }
        // Repartitioning can change node order. Match every original cell, part and shell before restoring stages.
        require(design.nodes().size() == nodes.size() && design.links().size() == edges.size());
        var mapped = new int[nodes.size()];
        var used = new HashSet<Integer>();
        var staged = new ArrayList<Node>();
        for (var node : design.nodes()) {
            int old = original(node);
            require(used.add(old));
            mapped[staged.size()] = old;
            var tag = nodes.getCompound(old);
            require(tag.contains("engine", Tag.TAG_INT) && tag.contains("parachute", Tag.TAG_INT));
            var updated = node.withStages(tag.getInt("engine"), tag.getInt("parachute"));
            if (tag.contains("recovery")) {
                require(node.isCommandNode());
                updated = updated.withRecovery(decode(RecoveryPlan.CODEC, tag.get("recovery")));
            }
            staged.add(updated);
        }
        var links = new ArrayList<Link>();
        for (var link : design.links()) {
            int a = mapped[link.first().node()];
            int b = mapped[link.second().node()];
            var tag = edges.remove(pair(a, b));
            require(tag != null && tag.contains("stage", Tag.TAG_INT));
            if (link.joint() != null) {
                var joint = link.joint();
                double target = tag.getDouble("target");
                double speed = tag.getDouble("speed");
                double rpm = tag.getDouble("rpm");
                int group = tag.getInt("group");
                require(joint.accepts(target, speed, group, rpm));
                link = link.withJoint(new ShipJoint(joint.firstIsBase(), joint.axis(), joint.origin(), joint.blocks(),
                        joint.performance(), target, speed, group, rpm));
            }
            links.add(link.withStage(tag.getInt("stage")));
        }
        return new ShipDesign(staged, links, stages);
    }

    private int original(Node node) {
        if (node.hull() != null) {
            int owner = owners.get(node.hullOrigin().offset(node.hull().firstBlock()));
            node.hull().forEachBlock((pos, state) -> require(owners.get(node.hullOrigin().offset(pos)) == owner));
            return owner;
        }
        for (int i = 0; i < nodes.size(); i++) {
            var tag = nodes.getCompound(i);
            if (node.part() != null) {
                var index = partIndices.get(i);
                if (index != null && parts.get(index).pose().equals(node.pose())) return i;
            } else if (node.shell().kind().name().equals(tag.getString("shell"))
                    && node.pose().equals(decode(PartPose.CODEC, tag.get("pose")))) {
                return i;
            }
        }
        throw new Problem("invalid");
    }
}
