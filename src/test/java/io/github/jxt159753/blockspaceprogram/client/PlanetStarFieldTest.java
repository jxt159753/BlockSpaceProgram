package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.TreeMap;
import org.junit.Test;

public class PlanetStarFieldTest {
    @Test
    public void seedReproducesTheWholeField() {
        var stars = PlanetStarField.generate(PlanetStarField.SEED);
        assertEquals(stars, PlanetStarField.generate(PlanetStarField.SEED));
        assertNotEquals(stars, PlanetStarField.generate(PlanetStarField.SEED + 1));
    }

    @Test
    public void fieldHasFiveMagnitudeTiersWithMoreFaintStars() {
        var stars = PlanetStarField.generate(PlanetStarField.SEED);
        assertEquals(20000, stars.size());

        var counts = new TreeMap<Float, Integer>();
        for (var star : stars) {
            counts.merge(star.brightness(), 1, Integer::sum);
        }
        assertEquals(5, counts.size());
        assertTrue(counts.lastKey() >= 4 * counts.firstKey());
        int previous = stars.size();
        for (int count : counts.values()) {
            assertTrue(count < previous);
            previous = count;
        }
    }

    @Test
    public void diskAndBulgeAddFaintStarsWithoutEmptyingThePoles() {
        var stars = PlanetStarField.generate(PlanetStarField.SEED);
        int disk = 0, pole = 0, center = 0, opposite = 0, bright = 0, brightInDisk = 0;
        for (var star : stars) {
            assertEquals(1.0, star.x() * star.x() + star.y() * star.y() + star.z() * star.z(), 1e-12);
            if (Math.abs(star.z()) < 0.15) disk++;
            if (Math.abs(star.z()) > 0.85) pole++;
            if (star.x() > 0.95) center++;
            if (star.x() < -0.95) opposite++;
            if (star.brightness() >= 0.75F) {
                bright++;
                if (Math.abs(star.z()) < 0.15) brightInDisk++;
            }
        }
        assertTrue(pole > 900);
        assertTrue(disk > 7 * pole);
        assertTrue(center > 2 * opposite);
        assertTrue(brightInDisk > 0 && brightInDisk < bright / 4);
    }
}
