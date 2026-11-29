package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShipExplosionBatchTest {
    @Test
    public void strengthIncreasesWithDryMassAndFuel() {
        float empty = ShipExplosionBatch.strength(50, 0);
        float full = ShipExplosionBatch.strength(50, 100);
        assertEquals(27, ShipExplosionBatch.strength(0, 0), 0);
        assertEquals(3.05, Math.cbrt(empty), 0.01);
        assertEquals(4.19, Math.cbrt(full), 0.01);
        assertTrue(ShipExplosionBatch.strength(200, 0) > empty);
        assertTrue(full > empty);
        assertTrue(ShipExplosionBatch.strength(50, 200) > full);
        assertEquals(512, ShipExplosionBatch.strength(Double.MAX_VALUE, Double.MAX_VALUE), 0);
    }

    @Test
    public void twentyHitsKeepFourCentersAndAccumulateAtTheNearest() {
        var batch = new ShipExplosionBatch();
        var centers = List.of(new Vector3d(0, 0, 0), new Vector3d(0, 12, 0),
                new Vector3d(12, 0, 0), new Vector3d(0, 0, 12));
        centers.forEach(center -> batch.add(center, 30));
        for (int hit = 0; hit < 16; hit++) {
            batch.add(new Vector3d(centers.get(hit % 4)).add(1, -1, 1), hit + 1);
        }

        var blasts = batch.blasts();
        assertEquals(4, blasts.size());
        for (int index = 0; index < 4; index++) {
            assertEquals(centers.get(index), blasts.get(index).center());
            assertEquals(58 + index * 4, blasts.get(index).strength(), 0);
        }
    }
}
