package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.HullLayerRadius.Cell;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.PayloadExtent;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Quad;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import org.junit.Test;

public class RevolvedProfileTest {
    @Test
    public void cylinderAreaVolumeAndSampleMassAgree() {
        var profile = new RevolvedProfile(List.of(new Ring(0, 2), new Ring(3, 2)));
        assertEquals(12 * Math.PI, profile.area(false), 1e-12);
        assertEquals(20 * Math.PI, profile.area(true), 1e-12);
        assertEquals(12 * Math.PI, profile.volume(), 1e-12);
        var samples = profile.samples(0, 2 * Math.PI, false);
        assertEquals(profile.area(false), samples.stream().mapToDouble(RevolvedProfile.Sample::weight).sum(), 1e-12);
        assertEquals(1.5, samples.stream().mapToDouble(sample -> sample.position().y() * sample.weight()).sum()
                / profile.area(false), 1e-12);
    }

    @Test
    public void frustumMeshHasSmoothUnitNormalsAnd48Sectors() {
        var profile = new RevolvedProfile(List.of(new Ring(0, 3), new Ring(4, 1)));
        assertEquals(2, profile.radiusAt(2), 1e-12);
        assertEquals(4 * Math.PI * Math.sqrt(20), profile.area(false), 1e-12);
        assertEquals(52 * Math.PI / 3, profile.volume(), 1e-12);
        var mesh = profile.mesh(0, 2 * Math.PI, false);
        assertEquals(48, mesh.size());
        assertEquals(mesh.get(0).c(), mesh.get(1).b());
        var normal = mesh.getFirst().a().normal();
        assertEquals(4 / Math.sqrt(20), normal.x(), 1e-12);
        assertEquals(2 / Math.sqrt(20), normal.y(), 1e-12);
        assertEquals(0, normal.z(), 1e-12);
    }

    @Test
    public void fairingDeckFitsCoaxialSquaresAndFallsBackToOccupiedCorners() {
        var deck = new ArrayList<Cell>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                deck.add(new Cell(x, z));
            }
        }
        assertEquals(1.5, HullLayerRadius.fit(deck, 0.5, 0.5), 0);
        assertEquals(Math.hypot(2.5, 1.5), HullLayerRadius.fit(deck, 1.5, 0.5), 1e-9);

        var cornerMissing = List.of(new Cell(0, 0), new Cell(1, 0), new Cell(0, 1));
        assertEquals(Math.sqrt(2), HullLayerRadius.fit(cornerMissing, 1, 1), 1e-9);
        assertEquals(Math.hypot(1.5, 0.5), HullLayerRadius.fit(cornerMissing, 0.5, 0.5), 1e-9);
    }

    @Test
    public void fairingDeckUsesTheSmoothTankLayerWhenOtherHullBlocksShareItsHeight() {
        var deck = new ArrayList<Cell>();
        var tanks = new HashMap<SmoothTankLayout.Cell, SmoothTankLayout.Tank>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                deck.add(new Cell(x, z));
                tanks.put(new SmoothTankLayout.Cell(x, 3, z), new SmoothTankLayout.Tank(0xffffff, true));
            }
        }
        deck.add(new Cell(2, 0));
        var layout = SmoothTankLayout.find(tanks).shells();
        assertEquals(1.5, HullLayerRadius.fit(deck, 0.5, 0.5, 3, layout), 0);
        assertEquals(Math.hypot(2.5, 1.5), HullLayerRadius.fit(deck, 1.5, 0.5, 3, layout), 1e-9);
    }

    @Test
    public void fairingMatchesTheThreePrototypeProfiles() {
        checkFairing(1, 1.5, 0, 0);
        checkFairing(2, 1.665, 0.679, 1);
        checkFairing(3, 2.372, 3.593, 4);
    }

    private static void checkFairing(int width, double radius, double rise, int lift) {
        var touching = RevolvedProfile.fairing(1.5, List.of(payload(width, 0, 3)), 1.5);
        assertEquals(lift, touching.lift());
        var cargo = payload(width, lift, lift + 3);
        var stand = payload(1, 0, lift);
        var fit = RevolvedProfile.fairing(1.5, lift == 0 ? List.of(cargo) : List.of(stand, cargo), 1.5);
        assertEquals(0, fit.lift());
        var profile = fit.profile();
        assertEquals(new Ring(-1, 1.5), profile.rings().getFirst());
        assertEquals(new Ring(0, 1.5), profile.rings().get(1));
        assertEquals(radius, profile.radius(), 0.004);
        if (rise > 0) {
            assertEquals(rise, profile.rings().get(2).y(), 0.004);
        }
        var geometry = profile.tessellateFairing(NoseConeProfile.OGIVE);
        assertTrue(clearance(geometry, cargo) >= 0.25 - 1e-9);
        if (lift > 0) {
            assertTrue(clearance(geometry, stand) >= 0.25 - 1e-9);
        }
    }

    @Test
    public void flareUsesCubicRingsAndChecksNarrowerPayloadInsideTheFlare() {
        var cargo = payload(3, 4, 7);
        var overhang = payload(2, 0, 1);
        assertEquals(2, RevolvedProfile.fairing(1.5, List.of(overhang, cargo), 1.5).lift());
        var raisedOverhang = payload(2, 2, 3);
        var fit = RevolvedProfile.fairing(1.5, List.of(raisedOverhang, cargo), 1.5);
        assertEquals(0, fit.lift());
        var shoulder = fit.profile().rings().get(2);
        assertEquals(1.5 * (shoulder.radius() - 1.5) / Math.tan(Math.toRadians(20)), shoulder.y(), 1e-9);

        var geometry = fit.profile().tessellateFairing(NoseConeProfile.OGIVE);
        double previous = 1.5;
        for (var ring : geometry.rings()) {
            if (ring.y() <= 0 || ring.y() > shoulder.y()) {
                continue;
            }
            double t = ring.y() / shoulder.y();
            assertEquals(1.5 + (shoulder.radius() - 1.5) * (3 * t * t - 2 * t * t * t), ring.radius(), 1e-9);
            assertTrue((ring.radius() - previous) / (shoulder.y() / 12) <= Math.tan(Math.toRadians(20)));
            previous = ring.radius();
        }
        assertTrue(clearance(geometry, raisedOverhang) >= 0.25 - 1e-9);
    }

    private static PayloadExtent payload(int width, double bottom, double top) {
        double half = width / 2.0;
        return new PayloadExtent(bottom, top, -half, -half, half, half);
    }

    private static double clearance(RevolvedProfile geometry, PayloadExtent payload) {
        return geometry.mesh(0, 2 * Math.PI, false).stream().mapToDouble(quad -> clearance(quad, payload))
                .min().orElseThrow();
    }

    private static double clearance(Quad quad, PayloadExtent payload) {
        var a = quad.a().position();
        var b = quad.b().position();
        var d = quad.d().position();
        double nx = (b.y() - a.y()) * (d.z() - a.z());
        double ny = (b.z() - a.z()) * (d.x() - a.x()) - (b.x() - a.x()) * (d.z() - a.z());
        double nz = -(b.y() - a.y()) * (d.x() - a.x());
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double x = nx >= 0 ? payload.maxX() : payload.minX();
        double y = ny >= 0 ? payload.top() : payload.bottom();
        double z = nz >= 0 ? payload.maxZ() : payload.minZ();
        double faceGap = ((a.x() - x) * nx + (a.y() - y) * ny + (a.z() - z) * nz) / length;
        double verticalGap = Math.max(payload.bottom() - b.y(), a.y() - payload.top());
        return Math.max(faceGap, verticalGap);
    }

    @Test
    public void rejectsInvalidRingCountAndOrder() {
        assertThrows(IllegalArgumentException.class, () -> new RevolvedProfile(List.of(new Ring(0, 1))));
        assertThrows(IllegalArgumentException.class, () -> new RevolvedProfile(Collections.nCopies(17, new Ring(0, 1))));
        assertThrows(IllegalArgumentException.class, () -> new RevolvedProfile(List.of(new Ring(0, 1), new Ring(-1, 1))));
        assertThrows(IllegalArgumentException.class, () -> new Ring(Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> new Ring(0, -1));
    }
}
