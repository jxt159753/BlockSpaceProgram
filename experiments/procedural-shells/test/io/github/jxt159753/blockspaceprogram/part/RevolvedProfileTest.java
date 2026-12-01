package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.*;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.collision.ProceduralCollision;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import org.junit.BeforeClass;
import org.junit.Test;

public class RevolvedProfileTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void cylinderAndFrustumUseExactMeasures() {
        var cylinder = new RevolvedProfile(List.of(new Ring(0, 1.25), new Ring(4, 1.25)));
        assertEquals(6.25 * Math.PI, cylinder.volume(), 1e-10);
        assertEquals(13.125 * Math.PI, cylinder.area(true), 1e-10);
        var taper = new RevolvedProfile(List.of(new Ring(0, 2), new Ring(3, 1)));
        assertEquals(7 * Math.PI, taper.volume(), 1e-10);
        assertEquals(3 * Math.PI * Math.sqrt(10), taper.area(false), 1e-10);
        assertEquals(1.5, taper.radiusAt(1.5), 1e-10);
    }

    @Test
    public void fairingHalvesHaveEqualAreaAndOppositeCentres() {
        var profile = new RevolvedProfile(List.of(new Ring(0, 2), new Ring(3, 2), new Ring(5, 0)));
        var first = new ProceduralPart(ProceduralPart.Kind.FAIRING, profile, 0, false);
        var second = new ProceduralPart(ProceduralPart.Kind.FAIRING, profile, 2, false);
        assertEquals(profile.area(false), first.massArea() + second.massArea(), 1e-10);
        assertEquals(first.massArea(), first.samples().stream().mapToDouble(RevolvedProfile.Sample::weight).sum(), 1e-10);
        assertEquals(first.center(), first.sampleCenter().x, 1e-10);
        assertEquals(first.center() * 2, first.sampleCenter().z + second.sampleCenter().z, 1e-10);
        assertTrue(first.sampleCenter().z > first.center());
        assertEquals(first.sampleCenter().y, second.sampleCenter().y, 1e-10);
    }

    @Test
    public void projectionUsesEachWindwardQuarterCellOnce() {
        var mesh = new RevolvedProfile(List.of(new Ring(0, 1), new Ring(4, 1))).mesh(0, 2 * Math.PI, true);
        Map<List<Integer>, Integer> front = new HashMap<>();
        ProfileProjection.rasterize(mesh, p -> new Point(p.x() - 2, p.y(), p.z()), (axis, positive, depth, u, v) -> {
            if (positive) {
                front.merge(List.of(axis, u, v), depth, Math::max);
            }
        });
        assertEquals(128, front.keySet().stream().filter(key -> key.getFirst() == 0).count());
        assertEquals(52, front.keySet().stream().filter(key -> key.getFirst() == 1).count());
        assertEquals(128, front.keySet().stream().filter(key -> key.getFirst() == 2).count());
        assertTrue(front.entrySet().stream().filter(entry -> entry.getKey().getFirst() == 1)
                .allMatch(entry -> entry.getValue() == 16));
    }

    @Test
    public void tankUsesRequestedConnectorSizesAndConfiguresMassIndependentlyOfCollision() {
        var material = new ProceduralShellMaterials.Material(4, 2, 1400, 1);
        var part = ProceduralPart.tank(10, 10, 16, true).bake(material);
        assertEquals(50 * 6.25 * Math.PI, part.properties().fuelCapacity().values().iterator().next(), 1e-8);
        assertEquals(65 * Math.PI, part.properties().mass(), 1e-8);
        assertEquals(List.of(10, 10), part.connectors().stream().map(PartConnector::sizeQuarters).toList());
        assertEquals(20, ProceduralCollision.cells(part, new BlockPos(1, 0, 1), OctahedralGroup.IDENTITY).size());
        var ghost = ProceduralPart.tank(10, 10, 16, false).bake(material);
        assertEquals(part.properties(), ghost.properties());
        assertEquals(1, ProceduralCollision.massFractions(ghost, BlockPos.ZERO, OctahedralGroup.IDENTITY)
                .values().stream().mapToDouble(Double::doubleValue).sum(), 1e-10);
        assertEquals(16, ProceduralPart.tank(32, 2, 64, true).profile().height(), 0);
        assertThrows(IllegalArgumentException.class, () -> ProceduralPart.tank(33, 2, 16, true));
    }
}