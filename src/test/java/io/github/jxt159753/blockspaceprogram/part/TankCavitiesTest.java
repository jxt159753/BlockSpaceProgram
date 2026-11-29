package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.BakedPart.StructureBlock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TankCavitiesTest {
    private static final ResourceLocation FUEL = ResourceLocation.parse("blockspaceprogram:fuel");
    private static final ResourceLocation OTHER_FUEL = ResourceLocation.parse("test:other_fuel");

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void countsSealedAirCells() {
        assertCapacity(100, shell(3, BlockPos.ZERO, wall()));

        var faces = shell(3, BlockPos.ZERO, wall());
        faces.keySet().removeIf(pos -> boundaryAxes(pos, 3) > 1);
        assertEquals(6, faces.size());
        assertCapacity(100, faces);

        var large = shell(5, BlockPos.ZERO, wall());
        assertCapacity(2700, large);
        large.put(new BlockPos(2, 2, 2), wall());
        assertCapacity(2600, large);
    }

    @Test
    public void rejectsHolesObstructionsAndMixedFuelWalls() {
        var shell = shell(5, BlockPos.ZERO, wall());
        var side = new BlockPos(0, 2, 2);
        shell.remove(side);
        assertCapacity(0, shell);

        shell.put(side, wall());
        var center = new BlockPos(2, 2, 2);
        shell.put(center, Blocks.STONE.defaultBlockState());
        assertCapacity(0, shell);

        shell.remove(center);
        shell.replaceAll((pos, state) -> pos.getX() == 0 ? Blocks.COPPER_BLOCK.defaultBlockState() : state);
        assertCapacity(0, shell);
    }

    @Test
    public void usesWeakestWallsAndSumsSeparateCavitiesByFuel() {
        var shell = shell(3, BlockPos.ZERO, wall());
        shell.put(new BlockPos(1, 1, 0), Blocks.GLASS.defaultBlockState());
        shell.putAll(shell(3, new BlockPos(3, 0, 0), wall()));
        shell.putAll(shell(3, new BlockPos(6, 0, 0), Blocks.COPPER_BLOCK.defaultBlockState()));
        var summary = summarize(shell);
        assertEquals(Map.of(FUEL, 160.0, OTHER_FUEL, 80.0), summary.properties().fuelCapacity());
        assertEquals(3, summary.fuelCavities().size());
        assertEquals(List.of(1L, 1L, 1L), summary.fuelCavities().stream().map(TankCavity::cellCount).toList());
        var saved = PartSummary.CODEC.encodeStart(JsonOps.INSTANCE, summary).getOrThrow();
        assertEquals(summary, PartSummary.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow());
    }

    private static void assertCapacity(double expected, Map<BlockPos, BlockState> blocks) {
        var summary = summarize(blocks);
        assertEquals(expected, summary.properties().fuelCapacity().getOrDefault(FUEL, 0.0), 0);
        assertEquals(expected > 0, summary.types().contains(PartType.FUEL_TANK));
    }

    private static PartSummary summarize(Map<BlockPos, BlockState> blocks) {
        return PartSummary.calculate(blocks.entrySet().stream().map(entry -> new StructureBlock(entry.getKey(), entry.getValue())).toList(),
                state -> null, state -> {
                    if (state.is(Blocks.IRON_BLOCK)) {
                        return new TankWallProperties(FUEL, 100);
                    }
                    if (state.is(Blocks.GLASS)) {
                        return new TankWallProperties(FUEL, 60);
                    }
                    return state.is(Blocks.COPPER_BLOCK) ? new TankWallProperties(OTHER_FUEL, 80) : null;
                }).orElseThrow();
    }

    private static BlockState wall() {
        return Blocks.IRON_BLOCK.defaultBlockState();
    }

    private static Map<BlockPos, BlockState> shell(int size, BlockPos origin, BlockState wall) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(size - 1, size - 1, size - 1))) {
            if (boundaryAxes(pos, size) > 0) {
                blocks.put(origin.offset(pos), wall);
            }
        }
        return blocks;
    }

    private static int boundaryAxes(BlockPos pos, int size) {
        int top = size - 1;
        return (pos.getX() == 0 || pos.getX() == top ? 1 : 0) + (pos.getY() == 0 || pos.getY() == top ? 1 : 0)
                + (pos.getZ() == 0 || pos.getZ() == top ? 1 : 0);
    }
}
