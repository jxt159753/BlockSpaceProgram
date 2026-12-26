package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Deterministic hull-only station, with a real docking link at the shaft seam. */
public final class StationHull {
    private StationHull() {}

    private static Map<BlockPos, BlockState> layout(int size) {
        return layout(size, BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState(),
                BlockSpaceProgram.DOCKING_INTERFACE.get().defaultBlockState());
    }

    static Map<BlockPos, BlockState> layout(int size, BlockState seat, BlockState dock) {
        if (size != 16000 && size != 32000 && size != 64000) {
            throw new IllegalArgumentException("Expected 16000, 32000 or 64000");
        }
        var cells = new HashMap<BlockPos, BlockState>();
        var frame = Blocks.IRON_BLOCK.defaultBlockState();
        var skin = Blocks.WHITE_CONCRETE.defaultBlockState();
        var panel = Blocks.BLUE_CONCRETE.defaultBlockState();
        for (int a = -2; a <= 2; a++) {
            for (int b = -2; b <= 2; b++) {
                if (Math.max(Math.abs(a), Math.abs(b)) != 2) continue;
                for (int x = -128; x < 128; x++) cells.put(new BlockPos(x, a, b), x % 16 == 0 ? frame : skin);
                for (int k = -60; k <= 60; k++) {
                    cells.put(new BlockPos(a, k, b), frame);
                    cells.put(new BlockPos(a, b, k), frame);
                }
            }
        }
        for (int y = -63; y <= 63; y++) {
            for (int z = -63; z <= 63; z++) {
                double radial = Math.abs(Math.hypot(y, z) - 60);
                if (radial >= 2.5) continue;
                for (int x = -2; x <= 2; x++) {
                    if (Math.abs(x) == 2 || radial >= 1.5) {
                        cells.put(new BlockPos(x, y, z), x == 0 ? frame : skin);
                    }
                }
            }
        }
        cells.put(new BlockPos(-64, 2, 0), seat);
        cells.put(new BlockPos(64, 2, 0), seat);
        cells.put(new BlockPos(8, 2, 0), dock.setValue(BlockStateProperties.FACING, Direction.EAST));
        cells.put(new BlockPos(9, 2, 0), dock.setValue(BlockStateProperties.FACING, Direction.WEST));
        for (int layer = 0; layer < 2; layer++) {
            for (int span = 3; span <= 110; span++) {
                for (int chord = 20; chord <= 121; chord++) {
                    for (int side = 0; side < 4; side++) {
                        if (cells.size() == size) return cells;
                        var pos = new BlockPos((side & 1) == 0 ? chord : -chord, layer, side < 2 ? span : -span);
                        cells.put(pos, chord % 16 == 0 || span % 16 == 0 ? frame : panel);
                    }
                }
            }
        }
        throw new IllegalStateException("Insufficient wing area");
    }

    private static ShipDesign half(Map<BlockPos, BlockState> cells) {
        var node = ShipDesign.Node.hull(HullRegion.capture(cells, BlockPos.ZERO), BlockPos.ZERO);
        return new ShipDesign(List.of(node), List.of(), 1);
    }

    public record Sample(ShipDesign design, int wireBytes, int savedBytes, double mergeMillis, double saveMillis,
            double loadMillis, double networkEncodeMillis) {}

    public static Sample measure(ServerLevel level, int size) throws IOException {
        var first = new HashMap<BlockPos, BlockState>();
        var second = new HashMap<BlockPos, BlockState>();
        layout(size).forEach((pos, state) -> (pos.getX() <= 8 ? first : second).put(pos, state));
        var left = half(first);
        var right = half(second);
        var from = ShipDocking.openPorts(left, new BitSet(), Set.of()).getFirst();
        var to = ShipDocking.openPorts(right, new BitSet(), Set.of()).getFirst();
        long start = System.nanoTime();
        var design = Objects.requireNonNull(ShipDocking.merge(left, right, PartPose.ROOT, from, to));
        if (!design.isValidLayout()) throw new IllegalStateException("Invalid docking seam");
        double merge = elapsed(start);
        start = System.nanoTime();
        int bytes = design.flightLayoutBytes(level.registryAccess());
        double network = elapsed(start);
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = new ByteArrayOutputStream();
        start = System.nanoTime();
        var tag = (CompoundTag) ShipDesign.FLIGHT_CODEC.encodeStart(ops, design).getOrThrow();
        NbtIo.writeCompressed(tag, saved);
        double save = elapsed(start);
        var input = new ByteArrayInputStream(saved.toByteArray());
        start = System.nanoTime();
        var restored = ShipDesign.FLIGHT_CODEC.parse(ops,
                NbtIo.readCompressed(input, NbtAccounter.create(64L * 1024 * 1024))).getOrThrow();
        double load = elapsed(start);
        if (restored.nodes().stream().mapToInt(n -> n.hull().size()).sum() != size
                || restored.bounds().getXsize() != 256) throw new IllegalStateException("Hull round trip failed");
        return new Sample(restored, bytes, saved.size(), merge, save, load, network);
    }

    public record Timings(int ticks, double elapsedMs, double writeMs, double peakWriteMs, double collisionMassMs,
            double projectionMs) {}

    /** Use normal flight layout synchronization and the same incremental builder as orbital restoration. */
    public static AssembledShipEntity spawn(ServerLevel space, ShipDesign design, Vec3 center, Consumer<Timings> ready) {
        var ship = Objects.requireNonNull(BlockSpaceProgram.ASSEMBLED_SHIP.get().create(space));
        var blueprint = new ItemStack(BlockSpaceProgram.SHIP_BLUEPRINT.get());
        blueprint.set(BlockSpaceProgram.FLIGHT_LAYOUT, design);
        ship.setBlueprint(blueprint);
        ship.setPos(center);
        SableShipBuilds.submit(ship, ship, design, new BitSet(), aero -> new ShipFlightState(design, ShipPropellantData.EMPTY,
                new BitSet(), ShipFlightState.initialStage(design), ShipDockingState.EMPTY, new BitSet(),
                ShipEngineSettings.EMPTY, aero), null, new CompoundTag(), () -> !ship.isRemoved(),
                job -> {
                    var flight = job.publish(new Vector3d(center.x, center.y, center.z), new Quaterniond());
                    ship.bindFlight(flight);
                    ship.setPos(flight.plotPosition());
                    try {
                        // Entity tracking may begin inside addFreshEntity().
                        ready.accept(job.timings());
                        if (!space.addFreshEntity(ship)) throw new IllegalStateException("Could not publish station");
                    } catch (RuntimeException error) {
                        flight.removeBodyNow();
                        ship.discard();
                        throw error;
                    }
                }, ship::discard);
        return ship;
    }

    public static void discard(AssembledShipEntity ship) {
        var pending = SableShipBuilds.find((ServerLevel) ship.level(), ship.getUUID());
        if (pending != null && pending.ship == ship) pending.cancel();
        if (ship.activeFlight() != null) ship.activeFlight().removeForOrbit();
        else ship.discard();
    }

    public static double elapsed(long started) {
        return (System.nanoTime() - started) / 1_000_000.0;
    }
}
