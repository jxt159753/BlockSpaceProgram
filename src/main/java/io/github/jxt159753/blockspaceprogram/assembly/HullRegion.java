package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.PartSummary;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.TankCavity;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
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
    private final LongSet cells;
    private final AABB bounds;
    private final double mass;
    private final List<StructureBlock> commandSeats;
    @Nullable private final StructureBlock probeCore;

    private HullRegion(Storage storage, LongSet cells, AABB bounds, double mass, List<StructureBlock> commandSeats,
            @Nullable StructureBlock probeCore) {
        this.storage = storage;
        this.cells = cells;
        this.bounds = bounds;
        this.mass = mass;
        this.commandSeats = List.copyOf(commandSeats);
        this.probeCore = probeCore;
    }

    static HullRegion capture(Map<BlockPos, BlockState> structure, BlockPos origin) {
        return capture(structure, origin, Vec3.atCenterOf(origin));
    }

    static HullRegion capture(Map<BlockPos, BlockState> structure, BlockPos origin, Vec3 selection) {
        var blocks = structure.keySet().stream().sorted()
                .map(pos -> new StructureBlock(pos.subtract(origin), visibleState(structure.get(pos)))).toList();
        var summary = PartSummary.calculateHull(blocks).orElseThrow(() -> new IllegalStateException("Invalid hull properties"));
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
        return decode(new Storage(palette, LongList.of(positions), IntList.of(indices), Optional.of(summary))).getOrThrow();
    }

    private static DataResult<HullRegion> decode(Storage storage) {
        var palette = storage.palette();
        var positions = storage.positions();
        var indices = storage.indices();
        if (positions.isEmpty() || positions.size() != indices.size() || palette.isEmpty()
                || palette.stream().anyMatch(material -> material.state().isAir())) {
            return DataResult.error(() -> "Invalid hull block palette or region length");
        }
        var seen = new LongOpenHashSet(positions.size());
        AABB box = null;
        double total = 0;
        double fuel = 0;
        var seats = new ArrayList<StructureBlock>();
        StructureBlock core = null;
        for (int i = 0; i < positions.size(); i++) {
            int material = indices.getInt(i);
            long position = positions.getLong(i);
            if (material < 0 || material >= palette.size() || !seen.add(position)) {
                return DataResult.error(() -> "Invalid hull block index or duplicate position");
            }
            var block = palette.get(material);
            total += block.mass();
            fuel += block.fuelCapacity();
            var pos = BlockPos.of(position);
            if (block.commandSeat()) {
                seats.add(new StructureBlock(pos, block.state()));
            }
            if (core == null && PartType.isProbeCore(block.state())) {
                core = new StructureBlock(pos, block.state());
            }
            var cell = new AABB(pos);
            box = box == null ? cell : box.minmax(cell);
        }
        if (!Double.isFinite(total + fuel)) {
            return DataResult.error(() -> "A hull needs finite mass and fuel capacity");
        }
        var summary = storage.summary().orElse(null);
        if (summary == null) {
            return DataResult.success(new HullRegion(storage, seen, box, total, List.of(), null));
        }
        if (summary.types().contains(PartType.COMMAND_POD) && seats.isEmpty()) {
            return DataResult.error(() -> "Hull command seats do not match its summary");
        }
        return DataResult.success(new HullRegion(storage, seen, box, total, seats, core));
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

    List<TankCavity> fuelCavities() {
        return storage.summary().map(PartSummary::fuelCavities).orElseGet(List::of);
    }

    @Nullable
    PartSummary summary() {
        return storage.summary().orElse(null);
    }

    List<StructureBlock> commandSeats() {
        return commandSeats;
    }

    @Nullable StructureBlock probeCore() {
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
        return cells.contains(position.asLong());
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
        var seats = commandSeats.stream().map(seat -> new StructureBlock(
                seat.pos().rotate(rotation).offset(shift), seat.state().rotate(rotation))).toList();
        var core = probeCore == null ? null : new StructureBlock(
                probeCore.pos().rotate(rotation).offset(shift), probeCore.state().rotate(rotation));
        return new HullRegion(new Storage(palette, LongList.of(positions), storage.indices(),
                storage.summary().map(summary -> summary.rotateYaw(axes))), new LongOpenHashSet(positions),
                PartPose.rotateBounds(axes, bounds), mass, seats, core);
    }

    boolean positionsMatch(Predicate<BlockPos> predicate) {
        return storage.positions().longStream().mapToObj(BlockPos::of).allMatch(predicate);
    }

    boolean blocksMatch(Predicate<BlockState> predicate) {
        return storage.indices().intStream().allMatch(index -> predicate.test(storage.palette().get(index).state()));
    }

    BlockPos firstBlock() {
        return BlockPos.of(storage.positions().getLong(0));
    }

    BlockPos minimumBlock() {
        return storage.positions().longStream().mapToObj(BlockPos::of).min(BlockPos::compareTo).orElseThrow();
    }

    void forEach(BiConsumer<BlockPos, Material> consumer) {
        for (int i = 0; i < size(); i++) {
            consumer.accept(BlockPos.of(storage.positions().getLong(i)), storage.palette().get(storage.indices().getInt(i)));
        }
    }

    public void forEachBlock(BiConsumer<BlockPos, BlockState> consumer) {
        forEach((pos, material) -> consumer.accept(pos, material.state()));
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
        return NoseConeBlock.visibleState(ConnectedHullBlock.visibleState(state));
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
