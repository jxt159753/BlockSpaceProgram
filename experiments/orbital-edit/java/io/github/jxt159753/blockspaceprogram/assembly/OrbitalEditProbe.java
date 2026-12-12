package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.HullBlock;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.netty.buffer.Unpooled;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;

/** Exercises real assembly and flight codecs. No pack, production commands or interaction listeners are changed. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class OrbitalEditProbe {
    static final Logger LOG = LogUtils.getLogger();
    private static final int SIZE = 8192;
    // The slide rail was added after the original test baseline.
    private static final ResourceLocation RAIL = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "slide_rail");
    private static final int SAMPLES = 24;
    private static final UUID SHIP = UUID.fromString("067eef12-7bb5-4af4-a95e-79ce6eb41585");
    private static final boolean SABLE = ModList.get().isLoaded("sable");

    private OrbitalEditProbe() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var command = Commands.literal("bsp_edit_probe").requires(source -> source.hasPermission(2));
        for (String task : List.of("bench", "physics", "store", "restore", "moon")) {
            command.then(Commands.literal(task).executes(context -> {
                var level = context.getSource().getServer().overworld();
                try {
                    if (task.equals("bench")) {
                        benchmark(level);
                    } else if (SABLE) {
                        EditPhysics.run(level, task);
                    } else {
                        LOG.info("Edit probe {} skipped: Sable absent", task);
                    }
                    return 1;
                } catch (RuntimeException exception) {
                    LOG.error("Edit probe failed: {}", task, exception);
                    return 0;
                }
            }));
        }
        event.getDispatcher().register(command);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (SABLE) EditPhysics.tick(event.getServer().overworld());
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        if (SABLE) EditPhysics.reset();
    }

    static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalStateException(reason);
    }

    static ShipDesign design(Map<BlockPos, BlockState> cells) {
        var hull = HullRegion.capture(cells, BlockPos.ZERO);
        return new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
    }

    static ShipDesign apply(ShipDesign source, Map<BlockPos, BlockState> edits) {
        var grid = new AssemblyHullEditor.Grid(source);
        require(source.nodes().size() == 1 && source.nodes().getFirst().hull() != null, "Only one hull per trial");
        for (var entry : edits.entrySet()) {
            var old = grid.blocks().get(entry.getKey());
            var state = entry.getValue();
            require(!connector(old) && !connector(state), "Protected interface");
            require(state.isAir() || !HullAssembly.isBoundary(state)
                    && HullBlock.canCapture(EmptyBlockGetter.INSTANCE, entry.getKey(), state), "Unsupported block");
        }
        var settings = AssemblyHullEditor.Settings.fromBlueprint(grid);
        var result = AssemblyHullEditor.apply(grid, settings, edits, SIZE);
        require(result.design() != null && result.error() == null, "Rebuild rejected: " + result.diagnostics());
        var updated = result.design();
        require(updated.nodes().size() == 1 && updated.nodes().getFirst().hull() != null
                && updated.links().isEmpty(), "Segmentation changed");
        int expected = source.hullBlockCount();
        for (var entry : edits.entrySet()) {
            if (grid.occupied(entry.getKey())) expected--;
            if (!entry.getValue().isAir()) expected++;
        }
        require(updated.hullBlockCount() == expected, "A removal detached another block");
        return updated;
    }

    private static boolean connector(BlockState state) {
        return state != null && (state.is(BlockSpaceProgram.SEPARATION_INTERFACE.get())
                || state.getBlock() instanceof JointBlock || state.is(BlockSpaceProgram.DOCKING_INTERFACE.get())
                || RAIL.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())));
    }

    private static void rejected(String name, ShipDesign design, BlockPos pos, BlockState state) {
        try {
            apply(design, Map.of(pos, state));
        } catch (IllegalStateException expected) {
            LOG.info("Edit probe rejected {}", name);
            return;
        }
        throw new IllegalStateException("Unexpectedly accepted " + name);
    }

    private static void benchmark(ServerLevel level) {
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        for (int i = 0; i < SIZE; i++) {
            var pos = new BlockPos(i % 32, i / 1024, i / 32 % 32);
            cells.put(pos, Blocks.STONE_BRICKS.defaultBlockState());
        }
        cells.put(BlockPos.ZERO, BlockSpaceProgram.PROBE_CORE.get().defaultBlockState());
        cells.put(new BlockPos(0, 0, 1), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
        var full = design(cells);
        rejected("overflow", full, new BlockPos(0, 8, 0), Blocks.STONE_BRICKS.defaultBlockState());
        var bridge = design(Map.of(BlockPos.ZERO, cells.get(BlockPos.ZERO), BlockPos.ZERO.east(),
                Blocks.STONE_BRICKS.defaultBlockState(), BlockPos.ZERO.east(2), Blocks.STONE_BRICKS.defaultBlockState()));
        rejected("split", bridge, BlockPos.ZERO.east(), Blocks.AIR.defaultBlockState());
        rejected("detached", bridge, BlockPos.ZERO.above(2), Blocks.STONE_BRICKS.defaultBlockState());
        rejected("block_entity", bridge, BlockPos.ZERO.above(), Blocks.CHEST.defaultBlockState());
        rejected("bearing", bridge, BlockPos.ZERO.above(), BlockSpaceProgram.BEARING.get().defaultBlockState());
        rejected("hinge", bridge, BlockPos.ZERO.above(), BlockSpaceProgram.HINGE.get().defaultBlockState());
        if (BuiltInRegistries.BLOCK.containsKey(RAIL)) {
            rejected("rail", bridge, BlockPos.ZERO.above(), BuiltInRegistries.BLOCK.get(RAIL).defaultBlockState());
        }
        rejected("docking", bridge, BlockPos.ZERO.above(), BlockSpaceProgram.DOCKING_INTERFACE.get().defaultBlockState());
        rejected("staging", bridge, BlockPos.ZERO.above(), BlockSpaceProgram.SEPARATION_INTERFACE.get().defaultBlockState());
        var change = new BlockPos(31, 7, 31);
        var place = Map.of(change, cells.remove(change));
        var partial = design(cells);
        var batch = new LinkedHashMap<BlockPos, BlockState>();
        for (int i = 0; i < 20; i++) {
            batch.put(new BlockPos(i, 7, 31), Blocks.POLISHED_ANDESITE.defaultBlockState());
        }
        LOG.info("Edit probe environment: Sable={} maxHeap={} processors={}", SABLE,
                Runtime.getRuntime().maxMemory(), Runtime.getRuntime().availableProcessors());
        measure(level, "place", partial, place);
        measure(level, "remove", full, Map.of(change, Blocks.AIR.defaultBlockState()));
        measure(level, "batch20", full, batch);
    }

    private static void measure(ServerLevel level, String task, ShipDesign before, Map<BlockPos, BlockState> changes) {
        var thread = ManagementFactory.getThreadMXBean();
        require(thread.isCurrentThreadCpuTimeSupported() && thread.isThreadCpuTimeEnabled(), "No CPU timing");
        long[] wall = new long[SAMPLES];
        long[] cpu = new long[SAMPLES];
        ShipDesign after = null;
        for (int i = -6; i < SAMPLES; i++) {
            long start = System.nanoTime();
            long threadStart = thread.getCurrentThreadCpuTime();
            after = apply(before, changes);
            long threadEnd = thread.getCurrentThreadCpuTime();
            long end = System.nanoTime();
            if (i < 0) continue;
            wall[i] = end - start;
            cpu[i] = threadEnd - threadStart;
        }
        int bytes = after.flightLayoutBytes(level.registryAccess());
        int delta = roundTrip(before, after, changes);
        int table = tablePatch(level, before, after);
        LOG.info("Edit probe {} existing assembly patch={} B", task, table);
        LOG.info("Edit probe {} blocks={} layout={} delta={} wallNs={} cpuNs={}", task, after.hullBlockCount(),
                bytes, delta, Arrays.toString(wall), Arrays.toString(cpu));
    }

    private static int tablePatch(ServerLevel level, ShipDesign before, ShipDesign after) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        try {
            AssemblyDesignPatch.CODEC.encode(buffer, AssemblyDesignPatch.between(before, after));
            int bytes = buffer.readableBytes();
            var decoded = AssemblyDesignPatch.CODEC.decode(buffer);
            require(!buffer.isReadable() && after.equals(decoded.apply(before)), "Assembly patch replay");
            return bytes;
        } finally {
            buffer.release();
        }
    }

    /** Uncompressed application payload. Replay from a known base layout, verify the result, discard the buffer. */
    private static int roundTrip(ShipDesign before, ShipDesign after, Map<BlockPos, BlockState> edits) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeUUID(SHIP);
            buffer.writeLong(105);
            buffer.writeLong(106);
            buffer.writeVarInt(0);
            buffer.writeDouble(12.5);
            buffer.writeVarInt(edits.size());
            edits.forEach((pos, state) -> {
                buffer.writeBlockPos(pos);
                buffer.writeVarInt(Block.getId(state));
            });
            int bytes = buffer.readableBytes();
            require(buffer.readUUID().equals(SHIP) && buffer.readLong() == 105 && buffer.readLong() == 106
                    && buffer.readVarInt() == 0 && buffer.readDouble() == 12.5, "Delta header");
            int count = buffer.readVarInt();
            var changes = new LinkedHashMap<BlockPos, BlockState>();
            for (int i = 0; i < count; i++) {
                changes.put(buffer.readBlockPos(), Block.stateById(buffer.readVarInt()));
            }
            require(!buffer.isReadable() && changes.equals(edits) && after.equals(apply(before, changes)), "Delta replay");
            return bytes;
        } finally {
            buffer.release();
        }
    }
}
