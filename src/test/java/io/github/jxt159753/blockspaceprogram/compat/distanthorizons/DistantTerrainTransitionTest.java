package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
        assertEquals(0, DistantTerrainTransition.fade(1_408, 2_048, 60_000, 4_000), 0);
        assertEquals(0.5F, DistantTerrainTransition.fade(1_984, 2_048, 60_000, 4_000), 0);
        assertEquals(1, DistantTerrainTransition.fade(2_560, 2_048, 60_000, 4_000), 0);
        assertEquals(0, DistantTerrainTransition.fade(1_980, 4_096, 60_000, 4_000), 0);
        assertEquals(0.5F, DistantTerrainTransition.fade(2_790, 4_096, 60_000, 4_000), 0);
        assertEquals(1, DistantTerrainTransition.fade(3_600, 4_096, 60_000, 4_000), 0);
    }

    @Test
    public void airlessWorldFadesByATenthOfItsRadius() {
        for (int distance : new int[] {2_048, 4_096}) {
            assertEquals(0, DistantTerrainTransition.fade(660, distance, 12_000, 0), 0);
            assertEquals(0.5F, DistantTerrainTransition.fade(930, distance, 12_000, 0), 0);
            assertEquals(1, DistantTerrainTransition.fade(1_200, distance, 12_000, 0), 0);
        }
    }

    @Test
    public void fogThicknessReturnsAsTheFogColorBrightens() {
        assertEquals(0, DistantTerrainTransition.fogThicknessWeight(0), 0);
        assertEquals(0, DistantTerrainTransition.fogThicknessWeight(40), 0);
        assertEquals(0.5F, DistantTerrainTransition.fogThicknessWeight(52), 0);
        assertEquals(1, DistantTerrainTransition.fogThicknessWeight(64), 0);
        assertEquals(1, DistantTerrainTransition.fogThicknessWeight(255), 0);
    }

    @Test
    public void lunarHorizonSeparatesRaysAtTheSpheresLimb() {
        float horizon = DistantTerrainTransition.horizonY(12_000, 1_000);
        assertTrue(-Math.sin(Math.toRadians(22)) > horizon);
        assertTrue(-Math.sin(Math.toRadians(23)) < horizon);
    }

    @Test
    public void distantEdgeFadesOverTheOuterQuarterOfTheRenderRadius() {
        assertEquals(0, DistantTerrainTransition.edgeWeight(2_867, 4_096), 0);
        assertEquals(0.5, DistantTerrainTransition.edgeWeight(3_379, 4_096), 0.001);
        assertEquals(1, DistantTerrainTransition.edgeWeight(3_891, 4_096), 0.001);
    }

    @Test
    public void irisDepthRequiresTheClipPlanesUsedToDrawTheLod() {
        float fov = (float) Math.toRadians(70);
        float aspect = 1088.0F / 608;
        float near = 21.95F;
        float far = 6_516;
        var projection = new Matrix4f().setPerspective(fov, aspect, 0.05F, 1_024);
        var modelView = new Matrix4f().rotateY(0.5F).rotateX(0.2F);
        var point = new Matrix4f(modelView).invert().transformPosition(new Vector3f(0, 0, -3_000));
        var ndc = new Matrix4f().setPerspective(fov, aspect, near, far).mul(modelView)
                .transformProject(new Vector3f(point));
        float depth = (ndc.z + 1) * 0.5F;
        ndc.z = depth * 2 - 1;

        var restored = DistantTerrainTransition.irisClipToWorld(projection, modelView, near, far)
                .transformProject(new Vector3f(ndc));
        var clamped = DistantTerrainTransition.irisClipToWorld(projection, modelView, 7.5F, far)
                .transformProject(new Vector3f(ndc));
        assertTrue(restored.distance(point) <= 1);
        assertTrue(clamped.distance(point) > 1_000);
    }
}
