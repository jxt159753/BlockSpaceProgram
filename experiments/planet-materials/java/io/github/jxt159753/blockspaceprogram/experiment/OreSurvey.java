package io.github.jxt159753.blockspaceprogram.experiment;

import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Read one generated chunk per tick. No blocks are placed or replaced by the sampler. */
@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID)
public final class OreSurvey {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SIDE = 16;
    private static final Deque<OreSurvey> PENDING = new ArrayDeque<>();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("bsp_ore_survey",
            Comparator.comparingLong(ChunkPos::toLong));
    private final ServerLevel level;
    private final Block marker;
    private final Map<Integer, Integer> bins = new TreeMap<>();
    private final int[] counts = new int[SIDE * SIDE];
    private int index;
    private int requested;
    private BlockPos first;
    private int minimum = Integer.MAX_VALUE;
    private int maximum = Integer.MIN_VALUE;

    private OreSurvey(ServerLevel level, Block marker) {
        this.level = level;
        this.marker = marker;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bsp_ore_survey")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    if (!PENDING.isEmpty()) return 0;
                    var server = context.getSource().getServer();
                    var moon = server.getLevel(ResourceKey.create(Registries.DIMENSION,
                            ResourceLocation.parse("blockspaceprogram:moon")));
                    if (moon == null) return 0;
                    PENDING.add(new OreSurvey(server.overworld(), Blocks.RAW_GOLD_BLOCK));
                    PENDING.add(new OreSurvey(moon, Blocks.RAW_IRON_BLOCK));
                    LOGGER.info("Ore survey started: seed={}, chunks per body={}", moon.getSeed(), SIDE * SIDE);
                    return 1;
                }));
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        PENDING.clear();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        var sample = PENDING.getFirst();
        if (sample.level.getServer() == event.getServer() && sample.scan()) PENDING.removeFirst();
    }

    private boolean scan() {
        int chunkX = index % SIDE + 64;
        int chunkZ = index / SIDE + 64;
        var chunks = level.getChunkSource();
        // Never block the server waiting for a full chunk. Retain a bounded window until sampled.
        while (requested < Math.min(index + 4, counts.length)) {
            var pos = new ChunkPos(requested % SIDE + 64, requested / SIDE + 64);
            chunks.addRegionTicket(TICKET, pos, 0, pos);
            requested++;
        }
        var chunk = chunks.getChunkNow(chunkX, chunkZ);
        if (chunk == null) return false;
        for (int section = 0; section < chunk.getSectionsCount(); section++) {
            var blocks = chunk.getSection(section);
            if (!blocks.maybeHas(state -> state.is(marker))) continue;
            int base = chunk.getSectionYFromSectionIndex(section) * 16;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!blocks.getBlockState(x, y, z).is(marker)) continue;
                        counts[index]++;
                        if (first == null) first = new BlockPos(chunkX * 16 + x, base + y, chunkZ * 16 + z);
                        bins.merge(base, 1, Integer::sum);
                        minimum = Math.min(minimum, base + y);
                        maximum = Math.max(maximum, base + y);
                    }
                }
            }
        }
        chunks.removeRegionTicket(TICKET, chunk.getPos(), 0, chunk.getPos());
        index++;
        if (index % 64 == 0) LOGGER.info("Ore survey progress: {} {}/{}", level.dimension().location(), index, counts.length);
        if (index != counts.length) return false;
        var stats = Arrays.stream(counts).summaryStatistics();
        long empty = Arrays.stream(counts).filter(count -> count == 0).count();
        LOGGER.info("Ore survey result: dimension={} biomes={} marker={} total={} mean={} min={} max={} empty={} "
                        + "yMin={} yMax={} bins={} first={}", level.dimension().location(),
                level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().size(), marker,
                stats.getSum(), stats.getAverage(), stats.getMin(), stats.getMax(), empty, minimum, maximum, bins, first);
        LOGGER.info("Ore survey counts: {}", Arrays.toString(counts));
        return true;
    }
}
