package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** An edit references existing regions, sending material only for added or changed cells. */
record AssemblyDesignPatch(List<NodeEdit> nodes, @Nullable List<Link> links, List<CellEdit> cells, int stageCount) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Geometry> GEOMETRY_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(Geometry.CODEC, AssemblyDesignPatch::quota);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Link>> LINKS_CODEC = ByteBufCodecs.fromCodecWithRegistries(
            Link.FLIGHT_CODEC.listOf(0, ShipDesign.MAX_ASSEMBLY_NODE_LINKS), AssemblyDesignPatch::quota);
    private static final StreamCodec<RegistryFriendlyByteBuf, NodeEdit> NODE_CODEC = StreamCodec.of((buffer, value) -> {
        buffer.writeByte(value.source());
        buffer.writeByte(value.engine());
        buffer.writeByte(value.parachute());
        buffer.writeBoolean(value.geometry() != null);
        if (value.geometry() != null) {
            GEOMETRY_CODEC.encode(buffer, value.geometry());
        }
    }, buffer -> new NodeEdit(buffer.readByte(), buffer.readByte(), buffer.readByte(),
            buffer.readBoolean() ? GEOMETRY_CODEC.decode(buffer) : null));
    private static final StreamCodec<RegistryFriendlyByteBuf, BlockState> STATE_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(BlockState.CODEC);
    private static final int MAX_CELL_EDITS = ShipDesign.MAX_FLIGHT_LAYOUT_BYTES;
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CellEdit>> CELLS_CODEC =
            StreamCodec.of(AssemblyDesignPatch::writeCells, AssemblyDesignPatch::readCells);

    static final StreamCodec<RegistryFriendlyByteBuf, AssemblyDesignPatch> CODEC = StreamCodec.composite(
            NODE_CODEC.apply(ByteBufCodecs.list(ShipDesign.MAX_ASSEMBLY_NODES)), AssemblyDesignPatch::nodes,
            ByteBufCodecs.optional(LINKS_CODEC), patch -> Optional.ofNullable(patch.links()),
            CELLS_CODEC, AssemblyDesignPatch::cells,
            ByteBufCodecs.VAR_INT, AssemblyDesignPatch::stageCount,
            (nodes, links, cells, stages) -> new AssemblyDesignPatch(nodes, links.orElse(null), cells, stages));

    private static void writeCells(RegistryFriendlyByteBuf buffer, List<CellEdit> cells) {
        var palette = new ArrayList<HullRegion.Material>();
        var indices = new HashMap<HullRegion.Material, Integer>();
        for (var cell : cells) {
            var material = cell.material();
            if (material != null && !indices.containsKey(material)) {
                indices.put(material, palette.size() + 1);
                palette.add(material);
            }
        }
        buffer.writeVarInt(palette.size());
        for (var material : palette) {
            STATE_CODEC.encode(buffer, material.state());
            buffer.writeDouble(material.mass());
            buffer.writeDouble(material.fuelCapacity());
            buffer.writeBoolean(material.commandSeat());
        }
        buffer.writeVarInt(cells.size());
        for (var cell : cells) {
            buffer.writeBlockPos(cell.pos());
            buffer.writeByte(cell.owner());
            buffer.writeVarInt(indices.getOrDefault(cell.material(), 0));
        }
    }

    private static List<CellEdit> readCells(RegistryFriendlyByteBuf buffer) {
        int size = cellCount(buffer);
        var palette = new ArrayList<HullRegion.Material>(size + 1);
        palette.add(null);
        for (int i = 0; i < size; i++) {
            palette.add(new HullRegion.Material(STATE_CODEC.decode(buffer), buffer.readDouble(), buffer.readDouble(), buffer.readBoolean()));
        }
        int count = cellCount(buffer);
        var cells = new ArrayList<CellEdit>(count);
        for (int i = 0; i < count; i++) {
            cells.add(new CellEdit(buffer.readBlockPos(), buffer.readByte(), palette.get(buffer.readVarInt())));
        }
        return List.copyOf(cells);
    }

    private static int cellCount(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_CELL_EDITS || count > buffer.readableBytes()) {
            throw new io.netty.handler.codec.DecoderException("Invalid assembly cell count " + count);
        }
        return count;
    }

    private static NbtAccounter quota() {
        return NbtAccounter.create(64L * ShipDesign.MAX_FLIGHT_LAYOUT_BYTES);
    }

    static AssemblyDesignPatch between(ShipDesign before, ShipDesign after) {
        var sources = matchNodes(before, after);
        int[] destinations = new int[before.nodes().size()];
        Arrays.fill(destinations, -1);
        var nodes = new ArrayList<NodeEdit>(after.nodes().size());
        boolean hullChanged = before.hullBlockCount() != after.hullBlockCount();
        int reusedHulls = 0;
        for (int i = 0; i < after.nodes().size(); i++) {
            var node = after.nodes().get(i);
            int source = sources[i];
            var old = source < 0 ? null : before.nodes().get(source);
            if (source >= 0) {
                destinations[source] = i;
            }
            boolean sameHull = old != null && old.hull() == node.hull() && old.pose().equals(node.pose());
            if (node.hull() != null && sameHull) {
                reusedHulls++;
            }
            Geometry geometry = old == null || !sameHull || !node.fairingSlices().equals(old.fairingSlices())
                    ? Geometry.of(node) : null;
            if (geometry != null && old != null && geometry.equals(Geometry.of(old))) {
                geometry = null;
            }
            nodes.add(new NodeEdit(source, node.engineStage(), node.parachuteStage(), geometry));
        }
        hullChanged |= reusedHulls != before.hullNodeCount() || reusedHulls != after.hullNodeCount();
        List<CellEdit> edits = hullChanged ? diffCells(before, after, destinations) : List.of();
        return new AssemblyDesignPatch(List.copyOf(nodes), before.links().equals(after.links()) ? null : after.links(),
                edits, after.stageCount());
    }

    private static int[] matchNodes(ShipDesign before, ShipDesign after) {
        if (before.nodes().size() == 1 && after.nodes().size() == 1 && before.hasHull() && after.hasHull()) {
            return new int[]{0};
        }
        var sources = new int[after.nodes().size()];
        Arrays.fill(sources, -1);
        var used = new boolean[before.nodes().size()];
        for (int i = 0; i < sources.length; i++) {
            var node = after.nodes().get(i);
            for (int j = 0; j < used.length; j++) {
                var old = before.nodes().get(j);
                if (!used[j] && node.pose().equals(old.pose()) && node.hull() == old.hull()
                        && Objects.equals(node.part(), old.part()) && Objects.equals(node.shell(), old.shell())) {
                    sources[i] = j;
                    used[j] = true;
                    break;
                }
            }
        }
        if (before.hasHull() && after.hasHull() && unmatchedHull(after, sources)) {
            var oldCells = owners(before);
            var overlaps = new int[sources.length][used.length];
            for (int i = 0; i < sources.length; i++) {
                if (sources[i] >= 0 || after.nodes().get(i).hull() == null) {
                    continue;
                }
                int[] row = overlaps[i];
                var node = after.nodes().get(i);
                var origin = node.hullOrigin();
                node.hull().forEach((pos, material) -> {
                    int owner = oldCells.get(BlockPos.offset(pos.asLong(), origin.getX(), origin.getY(), origin.getZ()));
                    if (owner >= 0) {
                        row[owner]++;
                    }
                });
            }
            // Keep the largest overlaps so a node renumbering does not move its cells.
            while (true) {
                int count = 0, bestNode = -1, bestSource = -1;
                for (int i = 0; i < sources.length; i++) {
                    if (sources[i] >= 0) {
                        continue;
                    }
                    for (int j = 0; j < used.length; j++) {
                        if (!used[j] && overlaps[i][j] > count) {
                            count = overlaps[i][j];
                            bestNode = i;
                            bestSource = j;
                        }
                    }
                }
                if (bestNode < 0) {
                    break;
                }
                sources[bestNode] = bestSource;
                used[bestSource] = true;
            }
        }
        return sources;
    }

    private static boolean unmatchedHull(ShipDesign layout, int[] sources) {
        for (int i = 0; i < sources.length; i++) {
            if (sources[i] < 0 && layout.nodes().get(i).hull() != null) {
                return true;
            }
        }
        return false;
    }

    private static List<CellEdit> diffCells(ShipDesign before, ShipDesign after, int[] destinations) {
        if (before.nodes().size() == 1 && after.nodes().size() == 1 && destinations[0] == 0) {
            var previous = before.nodes().getFirst();
            var target = after.nodes().getFirst();
            if (previous.hull() != null && target.hull() != null && previous.pose().equals(target.pose())) {
                var edits = new ArrayList<CellEdit>();
                var origin = target.hullOrigin();
                target.hull().changesSince(previous.hull(), (pos, material) ->
                        edits.add(new CellEdit(origin.offset(pos), material == null ? -1 : 0, material)));
                return List.copyOf(edits);
            }
        }
        var oldCells = owners(before);
        var edits = new ArrayList<CellEdit>();
        for (int i = 0; i < after.nodes().size(); i++) {
            var node = after.nodes().get(i);
            if (node.hull() == null) {
                continue;
            }
            int owner = i;
            var origin = node.hullOrigin();
            node.hull().forEach((pos, material) -> {
                var cell = origin.offset(pos);
                int old = oldCells.remove(cell.asLong());
                HullRegion.Material prior = old < 0 ? null : material(before.nodes().get(old), cell);
                boolean changed = !material.equals(prior);
                if (changed || destinations[old] != owner) {
                    edits.add(new CellEdit(cell, owner, changed ? material : null));
                }
            });
        }
        for (var left : oldCells.long2IntEntrySet()) {
            if (destinations[left.getIntValue()] >= 0) {
                edits.add(new CellEdit(BlockPos.of(left.getLongKey()), -1, null));
            }
        }
        return List.copyOf(edits);
    }

    ShipDesign apply(ShipDesign before) {
        int[] destinations = new int[before.nodes().size()];
        Arrays.fill(destinations, -1);
        var shapes = new ArrayList<Geometry>(nodes.size());
        var dirty = new boolean[nodes.size()];
        for (int i = 0; i < nodes.size(); i++) {
            var edit = nodes.get(i);
            if (edit.source() >= 0) {
                destinations[edit.source()] = i;
            }
            var geometry = edit.geometry();
            shapes.add(geometry);
            dirty[i] = geometry != null && geometry.hull().isPresent();
        }
        Long2IntOpenHashMap oldCells = cells.isEmpty() ? null : owners(before);
        for (var cell : cells) {
            int source = oldCells.get(cell.pos().asLong());
            if (source >= 0 && destinations[source] >= 0) {
                dirty[destinations[source]] = true;
            }
            if (cell.owner() >= 0) {
                dirty[cell.owner()] = true;
            }
        }
        var regions = new ArrayList<Map<BlockPos, HullRegion.Material>>(nodes.size());
        for (int i = 0; i < nodes.size(); i++) {
            Map<BlockPos, HullRegion.Material> blocks = null;
            if (dirty[i]) {
                blocks = new HashMap<>();
                var edit = nodes.get(i);
                Node source = edit.source() < 0 ? null : before.nodes().get(edit.source());
                if (source != null && source.hull() != null) {
                    var target = blocks;
                    var origin = source.hullOrigin();
                    source.hull().forEach((pos, material) -> target.put(origin.offset(pos), material));
                }
            }
            regions.add(blocks);
        }
        for (var edit : cells) {
            int source = oldCells.get(edit.pos().asLong());
            if (source >= 0 && destinations[source] >= 0) {
                regions.get(destinations[source]).remove(edit.pos());
            }
            if (edit.owner() >= 0) {
                var value = edit.material() == null ? material(before.nodes().get(source), edit.pos()) : edit.material();
                regions.get(edit.owner()).put(edit.pos(), value);
            }
        }
        var rebuilt = new ArrayList<Node>(nodes.size());
        for (int i = 0; i < nodes.size(); i++) {
            var edit = nodes.get(i);
            var source = edit.source() < 0 ? null : before.nodes().get(edit.source());
            var geometry = shapes.get(i);
            if (!dirty[i] && geometry == null) {
                rebuilt.add(source.withStages(edit.engine(), edit.parachute()));
                continue;
            }
            if (geometry == null) {
                geometry = Geometry.of(source);
            }
            HullRegion hull = null;
            if (geometry.hull().isPresent()) {
                var origin = BlockPos.containing(geometry.pose().position());
                var local = HashMap.<BlockPos, HullRegion.Material>newHashMap(regions.get(i).size());
                regions.get(i).forEach((pos, value) -> local.put(pos.subtract(origin), value));
                hull = HullRegion.restore(local, geometry.hull().orElseThrow());
            }
            rebuilt.add(new Node(geometry.part().orElse(null), geometry.pose(), edit.engine(), edit.parachute(),
                    hull, geometry.shell().orElse(null), geometry.slices()));
        }
        return new ShipDesign(rebuilt, links == null ? before.links() : links, stageCount);
    }

    private static Long2IntOpenHashMap owners(ShipDesign design) {
        var owner = new Long2IntOpenHashMap(design.hullBlockCount());
        owner.defaultReturnValue(-1);
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.hull() != null) {
                int index = i;
                var origin = node.hullOrigin();
                node.hull().forEach((pos, material) ->
                        owner.put(BlockPos.offset(pos.asLong(), origin.getX(), origin.getY(), origin.getZ()), index));
            }
        }
        return owner;
    }

    private static @Nullable HullRegion.Material material(Node node, BlockPos absolute) {
        return node.hull().at(absolute.subtract(node.hullOrigin()));
    }

    record NodeEdit(int source, int engine, int parachute, @Nullable Geometry geometry) {}

    record CellEdit(BlockPos pos, int owner, @Nullable HullRegion.Material material) {}

    record Geometry(PartPose pose, Optional<Part> part, Optional<HullRegion.Header> hull, Optional<RevolvedShell> shell,
                    List<SmoothFairingHulls.Slice> slices) {
        static final Codec<Geometry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartPose.CODEC.fieldOf("pose").forGetter(Geometry::pose),
                Part.CODEC.optionalFieldOf("part").forGetter(Geometry::part),
                HullRegion.Header.CODEC.optionalFieldOf("hull").forGetter(Geometry::hull),
                RevolvedShell.CODEC.optionalFieldOf("shell").forGetter(Geometry::shell),
                SmoothFairingHulls.Slice.CODEC.listOf().optionalFieldOf("fairing_slices", List.of()).forGetter(Geometry::slices)
        ).apply(instance, Geometry::new));

        static Geometry of(Node node) {
            return new Geometry(node.pose(), Optional.ofNullable(node.part()), Optional.ofNullable(node.hull()).map(HullRegion::header),
                    Optional.ofNullable(node.shell()), node.fairingSlices());
        }
    }
}
