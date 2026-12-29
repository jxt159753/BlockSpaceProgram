package io.github.jxt159753.blockspaceprogram.assembly;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;

import com.mojang.math.OctahedralGroup;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.PartSummary;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ShellMarkerBlock;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A sparse block region and its captured flight properties on the ship's block grid. */
public final class HullRegion {
    private static final Codec<LongList> POSITIONS = Codec.LONG_STREAM.xmap(
            stream -> LongList.of(stream.toArray()), LongList::longStream);
    private static final Codec<IntList> INDICES = Codec.INT_STREAM.xmap(
            stream -> IntList.of(stream.toArray()), IntList::intStream);
    private static final Codec<Storage> STORAGE = RecordCodecBuilder.create(instance -> instance.group(
            Material.CODEC.listOf().fieldOf("palette").forGetter(Storage::palette),
            POSITIONS.fieldOf("positions").forGetter(Storage::positions),
            INDICES.fieldOf("indices").forGetter(Storage::indices),
            PartSummary.CODEC.optionalFieldOf("summary").forGetter(Storage::summary)
    ).apply(instance, Storage::new));
    static final Codec<HullRegion> CODEC = STORAGE.comapFlatMap(HullRegion::decode, region -> region.storage);

    private final Storage storage;
    private final Long2IntOpenHashMap cells;
    private final AABB bounds;
    private final double mass;
    private final double blockFuelCapacity;
    private final List<HullBlock> commandSeats;
    @Nullable private final HullBlock probeCore;
    @Nullable private final BlockPos unpairedHalf;
    @Nullable private Header header;

    private HullRegion(Storage storage, Long2IntOpenHashMap cells, AABB bounds, double mass, double blockFuelCapacity,
            List<HullBlock> commandSeats, @Nullable HullBlock probeCore) {
        this.storage = storage;
        this.cells = cells;
        this.bounds = bounds;
        this.mass = mass;
        this.blockFuelCapacity = blockFuelCapacity;
        this.commandSeats = List.copyOf(commandSeats);
        this.probeCore = probeCore;
        this.unpairedHalf = findUnpairedHalf();
    }

    static HullRegion capture(Map<BlockPos, BlockState> structure, BlockPos origin) {
        return capture(structure, origin, Vec3.atCenterOf(origin), new ArrayList<>());
    }

    /** A fitting worker only needs geometry. Do not resolve flight data maps, seats or engine summaries here. */
    static HullRegion geometry(Map<BlockPos, BlockState> structure, BlockPos origin) {
        var cells = HashMap.<BlockPos, Material>newHashMap(structure.size());
        var palette = new HashMap<BlockState, Material>();
        structure.forEach((pos, state) -> cells.put(pos.subtract(origin),
                palette.computeIfAbsent(state, key -> new Material(key, 0, 0, false))));
        return restore(cells, new Header(Collections.min(cells.keySet()), Optional.empty(), Optional.empty()));
    }

    static HullRegion capture(Map<BlockPos, BlockState> structure, BlockPos origin, Vec3 selection,
            List<AssemblyDiagnostic> diagnostics) {
        var blocks = structure.keySet().stream().sorted()
                .map(pos -> new HullBlock(pos.subtract(origin), visibleState(structure.get(pos)))).toList();
        var summary = PartSummary.calculateHull(blocks, rejected -> {
            if (diagnostics.size() < AssemblyDiagnostic.MAX_ENTRIES) {
                var cells = rejected.cells().stream().limit(AssemblyDiagnostic.MAX_HIGHLIGHTS)
                        .map(cell -> new BlockPos(cell.x(), cell.y(), cell.z())).toList();
                var message = Component.translatable("assembly.blockspaceprogram.docking_ring_"
                        + rejected.problem().name().toLowerCase(Locale.ROOT));
                diagnostics.add(new AssemblyDiagnostic(AssemblyDiagnostic.Severity.ERROR, message, cells, List.of()));
            }
        }).orElseThrow(() -> new IllegalStateException("Invalid hull properties"));
        var palette = new ArrayList<Material>();
        var lookup = new HashMap<BlockState, Integer>();
        var positions = new long[blocks.size()];
        var indices = new int[blocks.size()];
        int closestSeat = -1;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (int index = 0; index < blocks.size(); index++) {
            var block = blocks.get(index);
            positions[index] = block.pos().asLong();
            indices[index] = lookup.computeIfAbsent(block.state(), state -> {
                int material = palette.size();
                var properties = BlockPartProperties.get(state);
                double fuel = properties.fuelCapacity().values().stream().mapToDouble(Double::doubleValue).sum();
                palette.add(new Material(state, properties.mass(), fuel, state.is(PartType.COMMAND_SEATS)));
                return material;
            });
            if (palette.get(indices[index]).commandSeat()) {
                double distance = Vec3.atCenterOf(origin.offset(block.pos())).distanceToSqr(selection);
                if (distance < closestDistance) {
                    closestSeat = index;
                    closestDistance = distance;
                }
            }
        }
        // Keep the selected seat first so it is the default for this node.
        if (closestSeat > 0) {
            long firstPos = positions[0];
            int firstMaterial = indices[0];
            positions[0] = positions[closestSeat];
            indices[0] = indices[closestSeat];
            positions[closestSeat] = firstPos;
            indices[closestSeat] = firstMaterial;
        }
        var region = decode(new Storage(palette, LongList.of(positions), IntList.of(indices), Optional.of(summary))).getOrThrow();
        region.header = new Header(region.firstBlock(), Optional.of(summary), Optional.empty());
        return region;
    }

    private static DataResult<HullRegion> decode(Storage storage) {
        var palette = storage.palette();
        var positions = storage.positions();
        var indices = storage.indices();
        if (positions.isEmpty() || positions.size() != indices.size() || palette.isEmpty()
                || palette.stream().anyMatch(material -> material.state().isAir())) {
            return DataResult.error(() -> "Invalid hull block palette or region length");
        }
        var seen = new Long2IntOpenHashMap(positions.size());
        seen.defaultReturnValue(-1);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        double total = 0;
        double fuel = 0;
        var seats = new ArrayList<HullBlock>();
        HullBlock core = null;
        for (int i = 0; i < positions.size(); i++) {
            int material = indices.getInt(i);
            long position = positions.getLong(i);
            if (material < 0 || material >= palette.size() || seen.putIfAbsent(position, material) >= 0) {
                return DataResult.error(() -> "Invalid hull block index or duplicate position");
            }
            var block = palette.get(material);
            total += block.mass();
            fuel += block.fuelCapacity();
            if (block.commandSeat()) {
                seats.add(new HullBlock(BlockPos.of(position), block.state()));
            }
            if (storage.summary().isPresent() && core == null && PartType.isProbeCore(block.state())) {
                core = new HullBlock(BlockPos.of(position), block.state());
            }
            int x = BlockPos.getX(position), y = BlockPos.getY(position), z = BlockPos.getZ(position);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }
        if (!Double.isFinite(total + fuel)) {
            return DataResult.error(() -> "A hull needs finite mass and fuel capacity");
        }
        var box = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0);
        var summary = storage.summary().orElse(null);
        if (summary == null) {
            return DataResult.success(new HullRegion(storage, seen, box, total, fuel, List.of(), null));
        }
        if (summary.types().contains(PartType.COMMAND_POD) && seats.isEmpty()) {
            return DataResult.error(() -> "Hull command seats do not match its summary");
        }
        return DataResult.success(new HullRegion(storage, seen, box, total, fuel, seats, core));
    }

    public int size() {
        return storage.positions().size();
    }

    public AABB bounds() {
        return bounds;
    }

    double mass() {
        return mass;
    }

    double unassignedFuelPerBlock(double capacity) {
        // Older hull summaries may store capacity beyond the individual block contributions.
        return Math.max(0, capacity - blockFuelCapacity) / size();
    }

    @Nullable
    PartSummary summary() {
        return storage.summary().orElse(null);
    }

    List<HullBlock> commandSeats() {
        return commandSeats;
    }

    @Nullable HullBlock probeCore() {
        return probeCore;
    }

    double commandDistanceSquared(Vec3 localClick) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < size(); i++) {
            var material = storage.palette().get(storage.indices().getInt(i));
            if (material.state().is(PartType.CONTROL_CORES)) {
                var center = Vec3.atCenterOf(BlockPos.of(storage.positions().getLong(i)));
                nearest = Math.min(nearest, center.distanceToSqr(localClick));
            }
        }
        return nearest;
    }

    boolean contains(BlockPos position) {
        return cells.containsKey(position.asLong());
    }

    @Nullable
    static DoubleBlockHalf doubleHalf(BlockState state) {
        var half = state.getOptionalValue(DOUBLE_BLOCK_HALF).orElse(null);
        // A pitcher crop only grows an upper half at age 3.
        if (half == DoubleBlockHalf.LOWER && state.getBlock() instanceof PitcherCropBlock
                && state.getValue(PitcherCropBlock.AGE) < 3) {
            return null;
        }
        return half;
    }

    @Nullable
    BlockPos unpairedHalf() {
        return unpairedHalf;
    }

    @Nullable
    private BlockPos findUnpairedHalf() {
        // Regions can be damaged or separated independently. Both halves must stay in one region.
        if (storage.palette().stream().noneMatch(material -> material.state().hasProperty(DOUBLE_BLOCK_HALF))) {
            return null;
        }
        for (int i = 0; i < size(); i++) {
            var state = storage.palette().get(storage.indices().getInt(i)).state();
            var half = doubleHalf(state);
            if (half == null) continue;
            var pos = BlockPos.of(storage.positions().getLong(i));
            var neighbor = pos.relative(half.getDirectionToOther());
            var other = at(neighbor);
            if (!BlockPos.of(neighbor.asLong()).equals(neighbor) || other == null
                    || other.state() != state.setValue(DOUBLE_BLOCK_HALF, half.getOtherHalf())) {
                return pos;
            }
        }
        return null;
    }

    HullRegion rotate(OctahedralGroup axes) {
        if (axes == PartPose.ROOT.rotation()) {
            return this;
        }
        var rotation = PartPose.yaw(axes);
        // Rotating the center accounts for the lower corner changing on reversed axes.
        BlockPos shift = BlockPos.containing(PartPose.rotate(axes, new Vec3(0.5, 0.5, 0.5)));
        var positions = storage.positions().longStream()
                .map(pos -> BlockPos.of(pos).rotate(rotation).offset(shift).asLong()).toArray();
        var palette = storage.palette().stream()
                .map(material -> new Material(material.state().rotate(rotation), material.mass(), material.fuelCapacity(),
                        material.commandSeat())).toList();
        var seats = commandSeats.stream().map(seat -> new HullBlock(
                seat.pos().rotate(rotation).offset(shift), seat.state().rotate(rotation))).toList();
        var core = probeCore == null ? null : new HullBlock(
                probeCore.pos().rotate(rotation).offset(shift), probeCore.state().rotate(rotation));
        var rotated = new Long2IntOpenHashMap(positions, storage.indices().toIntArray());
        rotated.defaultReturnValue(-1);
        return new HullRegion(new Storage(palette, LongList.of(positions), storage.indices(),
                storage.summary().map(summary -> summary.rotateYaw(axes))), rotated,
                PartPose.rotateBounds(axes, bounds), mass, blockFuelCapacity, seats, core);
    }

    boolean positionsMatch(Predicate<BlockPos> predicate) {
        return storage.positions().longStream().mapToObj(BlockPos::of).allMatch(predicate);
    }

    BlockPos firstBlock() {
        return BlockPos.of(storage.positions().getLong(0));
    }

    BlockPos minimumBlock() {
        return storage.positions().longStream().mapToObj(BlockPos::of).min(BlockPos::compareTo).orElseThrow();
    }

    void forEach(BiConsumer<BlockPos, Material> consumer) {
        forEach(0, size(), consumer);
    }

    void forEach(int first, int end, BiConsumer<BlockPos, Material> consumer) {
        for (int i = first; i < end; i++) {
            consumer.accept(BlockPos.of(storage.positions().getLong(i)), storage.palette().get(storage.indices().getInt(i)));
        }
    }

    public void forEachBlock(BiConsumer<BlockPos, BlockState> consumer) {
        forEach((pos, material) -> consumer.accept(pos, material.state()));
    }

    @Nullable
    Material at(BlockPos pos) {
        int index = cells.get(pos.asLong());
        return index < 0 ? null : storage.palette().get(index);
    }

    /** Reports only changed cells between two regions in the same frame. A null material removes the cell. */
    void changesSince(HullRegion before, BiConsumer<BlockPos, Material> change) {
        for (int i = 0; i < size(); i++) {
            long position = storage.positions().getLong(i);
            var material = storage.palette().get(storage.indices().getInt(i));
            int previous = before.cells.get(position);
            if (previous < 0 || !material.equals(before.storage.palette().get(previous))) {
                change.accept(BlockPos.of(position), material);
            }
        }
        for (int i = 0; i < before.size(); i++) {
            long position = before.storage.positions().getLong(i);
            if (!cells.containsKey(position)) {
                change.accept(BlockPos.of(position), null);
            }
        }
    }

    Header header() {
        if (header != null) {
            return header;
        }
        var positions = storage.positions();
        var first = firstBlock();
        // Capture sorts cells, then swaps the selected seat with the first cell.
        // An older or rotated layout can have a different order.
        var minimum = minimumBlock();
        var previous = minimum;
        for (int i = 1; i < positions.size(); i++) {
            var next = BlockPos.of(positions.getLong(i));
            if (next.equals(minimum)) {
                next = first;
            }
            if (previous.compareTo(next) >= 0) {
                header = new Header(first, storage.summary(), Optional.of(positions));
                return header;
            }
            previous = next;
        }
        header = new Header(first, storage.summary(), Optional.empty());
        return header;
    }

    static HullRegion restore(Map<BlockPos, Material> cells, Header header) {
        var sorted = cells.keySet().stream().sorted().toList();
        var indicesByMaterial = new HashMap<Material, Integer>();
        var palette = new ArrayList<Material>();
        for (var position : sorted) {
            var material = cells.get(position);
            if (!indicesByMaterial.containsKey(material)) {
                indicesByMaterial.put(material, palette.size());
                palette.add(material);
            }
        }
        var positions = header.order().orElseGet(() -> {
            var order = sorted.stream().mapToLong(BlockPos::asLong).toArray();
            int first = java.util.Collections.binarySearch(sorted, header.first());
            order[first] = order[0];
            order[0] = header.first().asLong();
            return LongList.of(order);
        });
        var indices = positions.longStream().mapToInt(pos -> indicesByMaterial.get(cells.get(BlockPos.of(pos)))).toArray();
        var region = decode(new Storage(palette, positions, IntList.of(indices), header.summary())).getOrThrow();
        region.header = header;
        return region;
    }

    record Header(BlockPos first, Optional<PartSummary> summary, Optional<LongList> order) {
        static final Codec<Header> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("first").forGetter(Header::first),
                PartSummary.CODEC.optionalFieldOf("summary").forGetter(Header::summary),
                POSITIONS.optionalFieldOf("order").forGetter(Header::order)
        ).apply(instance, Header::new));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof HullRegion region && storage.equals(region.storage);
    }

    @Override
    public int hashCode() {
        return storage.hashCode();
    }

    private static BlockState visibleState(BlockState state) {
        return ShellMarkerBlock.visibleState(ConnectedHullBlock.visibleState(state));
    }

    private record Storage(List<Material> palette, LongList positions, IntList indices, Optional<PartSummary> summary) {
        private Storage {
            palette = List.copyOf(palette);
        }
    }

    record Material(BlockState state, double mass, double fuelCapacity, boolean commandSeat) {
        private static final Codec<Material> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockState.CODEC.fieldOf("state").forGetter(Material::state),
                Codec.doubleRange(0, Double.MAX_VALUE).fieldOf("mass").forGetter(Material::mass),
                Codec.doubleRange(0, Double.MAX_VALUE).optionalFieldOf("fuel_capacity", 0.0).forGetter(Material::fuelCapacity),
                Codec.BOOL.optionalFieldOf("command_seat", false).forGetter(Material::commandSeat)
        ).apply(instance, Material::new));

        Material {
            state = visibleState(state);
        }
    }
}
