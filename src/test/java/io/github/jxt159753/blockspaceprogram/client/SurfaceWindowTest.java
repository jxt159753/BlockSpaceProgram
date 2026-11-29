package io.github.jxt159753.blockspaceprogram.client;

import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;

public class SurfaceWindowTest {
    @Test public void everyRetainedChunkHasItsOwnCompleteTile() {
        var window = new SurfaceWindow(-34, 70);
        var tiles = new HashSet<Integer>();
        for (int z = 38; z <= 102; z++) {
            for (int x = -66; x <= -2; x++) {
                assertTrue(window.contains(x, z));
                assertTrue(tiles.add(SurfaceWindow.tile(x, z)));
                int tile = SurfaceWindow.tile(x, z);
                assertEquals(tile % SurfaceWindow.CHUNKS * 16 + 15, SurfaceWindow.texel(x * 16 + 15));
                assertEquals(tile / SurfaceWindow.CHUNKS * 16, SurfaceWindow.texel(z * 16));
            }
        }
        assertFalse(window.contains(-67, 70));
        assertFalse(window.contains(-34, 103));
        assertEquals(SurfaceWindow.tile(-66, 38), SurfaceWindow.tile(-1, 38));
    }

    @Test public void bodyLongitudeMapsBackToTheAdjacentBlockAtDistantWorldCoordinates() {
        double circumference = 377088;
        for (int cx : new int[] {-1800000, -11785, -11784, -1, 0, 11784, 1800000}) {
            var window = new SurfaceWindow(cx, -6);
            for (int offset : new int[] {-511, -1, 0, 1, 511}) {
                int x = window.centerX() + offset;
                double longitude = Math.IEEEremainder((x + 0.5) / circumference, 1.0) * (2 * Math.PI);
                double delta = Math.IEEEremainder(longitude / (2 * Math.PI) * circumference
                        - window.longitudeCenter(circumference), circumference);
                assertEquals(offset + 0.5, delta, 1e-6);
                assertEquals(SurfaceWindow.texel(x), Math.floorMod(SurfaceWindow.texel(window.centerX())
                        + (int) Math.floor(delta), SurfaceWindow.SIDE));
            }
        }
    }
}
