package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HullSummaryTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void savedCapacitySurvivesRemovalOfCavityGeometry() {
        var blocks = List.of(new HullBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var summary = PartSummary.calculateHull(blocks).orElseThrow();
        var saved = PartSummary.CODEC.encodeStart(JsonOps.INSTANCE, summary).getOrThrow().getAsJsonObject();
        saved.getAsJsonObject("properties").add("fuel_capacity", JsonParser.parseString("{\"blockspaceprogram:fuel\":50}"));
        saved.add("fuel_cavities", JsonParser.parseString("[{\"capacity_per_cell\":50}]"));

        var decoded = PartSummary.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        assertEquals(50, decoded.properties().fuelCapacity().values().stream().mapToDouble(Double::doubleValue).sum(), 0);
    }

    @Test
    public void matchesSummariesCapturedBeforeExtraction() throws Exception {
        var actual = new JsonArray();
        for (var structure : structures()) {
            var origin = new BlockPos(
                    structure.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                    structure.keySet().stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                    structure.keySet().stream().mapToInt(BlockPos::getZ).min().orElseThrow());
            var blocks = structure.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(entry -> new HullBlock(entry.getKey().subtract(origin), entry.getValue())).toList();
            var summary = PartSummary.calculateHull(blocks, state -> state.is(Blocks.DISPENSER)
                    ? new PartRcsThruster.Performance(350, 220, 30) : null).orElseThrow();
            var encoded = PartSummary.CODEC.encodeStart(JsonOps.INSTANCE, summary).getOrThrow().getAsJsonObject();
            if (!encoded.has("engines")) {
                encoded.add("engines", new JsonArray());
            }
            actual.add(encoded);
        }
        // Reference summaries use the same block states and local coordinates.
        try (var input = getClass().getResourceAsStream("/hull-summaries.json");
                var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            var expected = JsonParser.parseReader(reader).getAsJsonArray();
            assertEquals(expected.size(), actual.size());
            for (int i = 0; i < expected.size(); i++) {
                assertEquals("Structure " + i, expected.get(i), actual.get(i));
            }
        }
    }

    private static List<Map<BlockPos, BlockState>> structures() {
        var stone = Blocks.STONE.defaultBlockState();
        var iron = Blocks.IRON_BLOCK.defaultBlockState();
        var slab = Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
        var nozzle = Blocks.DISPENSER.defaultBlockState();
        var structures = new ArrayList<>(List.of(
                Map.of(BlockPos.ZERO, stone),
                Map.of(BlockPos.ZERO, iron),
                Map.of(BlockPos.ZERO, slab, new BlockPos(2, 0, 0), slab),
                Map.of(BlockPos.ZERO, stone, new BlockPos(2, 0, 0), stone),
                Map.of(BlockPos.ZERO, iron, new BlockPos(1, 1, 1), iron),
                Map.of(new BlockPos(8, 16, 24), nozzle.setValue(BlockStateProperties.FACING, Direction.EAST),
                        new BlockPos(9, 16, 24), nozzle.setValue(BlockStateProperties.FACING, Direction.WEST))));
        var shell = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(6, 6, 6))) {
            if (pos.getX() == 0 || pos.getX() == 6 || pos.getY() == 0 || pos.getY() == 6
                    || pos.getZ() == 0 || pos.getZ() == 6) {
                shell.put(pos.immutable(), Blocks.SMOOTH_STONE.defaultBlockState());
            }
        }
        shell.remove(new BlockPos(3, 1, 0));
        shell.remove(new BlockPos(3, 2, 0));
        structures.add(shell);
        // Deterministic asymmetric fixtures at mixed positive and negative world coordinates.
        for (int i = 0; i < 20; i++) {
            var shape = new LinkedHashMap<BlockPos, BlockState>();
            var origin = new BlockPos(-17 + i, 3 + i, -4 - i);
            for (int j = 0; j < 4 + i; j++) {
                var pos = origin.offset((j * (i + 2) + i) % 9, (j * 2 + i) % 7, j / 4);
                var state = j % 4 == 0 ? nozzle.setValue(BlockStateProperties.FACING, Direction.values()[j % 6]) : stone;
                shape.put(pos, state);
            }
            structures.add(shape);
        }
        return structures;
    }
}
