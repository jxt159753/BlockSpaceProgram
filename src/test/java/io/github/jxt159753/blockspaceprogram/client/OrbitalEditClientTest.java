package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.client.OrbitalEditClient.Placement;
import io.github.jxt159753.blockspaceprogram.client.OrbitalEditClient.Predictions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class OrbitalEditClientTest {
    private final Predictions predictions = new Predictions();
    private final UUID ship = UUID.randomUUID();
    private final UUID plot = UUID.randomUUID();
    private final BlockPos target = new BlockPos(20_481_032, 129, 20_481_032);
    private final Placement placed = new Placement(ship, plot, Blocks.AIR.defaultBlockState(),
            Blocks.IRON_BLOCK.defaultBlockState(), 5, 120);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void nextClickCanTargetAPredictedBlockOnlyOnTheSameShipAndPlot() {
        assertTrue(predictions.add(target, placed));
        assertEquals(5, predictions.versionAt(target, ship, plot));
        assertEquals(-1, predictions.versionAt(target, UUID.randomUUID(), plot));
        assertEquals(-1, predictions.versionAt(target, ship, UUID.randomUUID()));
        assertEquals(-1, predictions.versionAt(target.above(), ship, plot));
    }

    @Test
    public void serverBlockUpdateWinsEvenWhenFollowedByAPreviewClear() {
        predictions.add(target, placed);
        predictions.verified(target);
        assertNull(predictions.finish(target, ship));
        assertEquals(-1, predictions.versionAt(target, ship, plot));
    }

    @Test
    public void rejectionRestoresOnlyTheMatchingPredictionAndAllowsRetry() {
        assertTrue(predictions.add(target, placed));
        assertFalse(predictions.add(target, placed));
        assertTrue(predictions.add(target.east(), placed));
        assertNull(predictions.finish(target, UUID.randomUUID()));
        assertSame(placed, predictions.finish(target, ship));
        assertEquals(5, predictions.versionAt(target.east(), ship, plot));
        assertTrue(predictions.add(target, placed));
    }

    @Test
    public void timeoutOnlyRevertsUnconfirmedBlocksOnce() {
        var expired = new HashMap<BlockPos, Placement>();
        predictions.add(target, placed);
        predictions.add(target.above(), placed);
        predictions.verified(target.above());
        predictions.expire(119, expired::put);
        assertTrue(expired.isEmpty());
        predictions.expire(120, expired::put);
        assertEquals(Map.of(target, placed), expired);
        assertNull(predictions.finish(target, ship));
    }

    @Test
    public void rollbackLeavesOtherPlotsAndNewerStatesUntouched() {
        assertTrue(placed.canRollback(plot, placed.placed()));
        assertFalse(placed.canRollback(UUID.randomUUID(), placed.placed()));
        assertFalse(placed.canRollback(plot, Blocks.GOLD_BLOCK.defaultBlockState()));
    }
}
