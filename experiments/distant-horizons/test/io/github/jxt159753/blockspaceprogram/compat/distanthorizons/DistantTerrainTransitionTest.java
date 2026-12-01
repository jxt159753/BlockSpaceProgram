package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DistantTerrainTransitionTest {
    @Test
    public void usesOnlyCurvatureRatiosDhCanRender() {
        assertEquals(106, DistantTerrainTransition.curvatureRatio(60_000, 5_000));
        assertEquals(531, DistantTerrainTransition.curvatureRatio(12_000, 5_000));
        assertEquals(0, DistantTerrainTransition.curvatureRatio(6_371_000, 5_000));
        assertEquals(0, DistantTerrainTransition.curvatureRatio(1_000, 5_000));
    }

    @Test
    public void fadeTracksLodDistanceWithinTheAtmosphere() {
        assertEquals(0, DistantTerrainTransition.fade(1_280, 2_048, 60_000, 4_000), 0);
        assertEquals(0.5F, DistantTerrainTransition.fade(1_920, 2_048, 60_000, 4_000), 0);
        assertEquals(1, DistantTerrainTransition.fade(2_560, 2_048, 60_000, 4_000), 0);
        assertEquals(1, DistantTerrainTransition.fade(3_800, 4_096, 60_000, 4_000), 0);
    }

    @Test
    public void airlessWorldFadesByATenthOfItsRadius() {
        assertEquals(0, DistantTerrainTransition.fade(600, 4_096, 12_000, 0), 0);
        assertEquals(0.5F, DistantTerrainTransition.fade(900, 4_096, 12_000, 0), 0);
        assertEquals(1, DistantTerrainTransition.fade(1_200, 4_096, 12_000, 0), 0);
    }
}
