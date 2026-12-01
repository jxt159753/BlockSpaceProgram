package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.PayloadExtent;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.Collections;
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
    public void fairingMatchesTheThreePrototypeProfiles() {
        checkFairing(5, Math.hypot(1.5, 1.5), 3.535533906, 9.303300859);
        checkFairing(3, Math.hypot(2.5, 2.5), 3.785533906, 9.678300859);
        checkFairing(3, Math.hypot(1.5, 1.5), 2.371320344, 7.556980515);
    }

    private static void checkFairing(int deck, double cargoRadius, double maximumRadius, double tip) {
        var profile = RevolvedProfile.fairing(deck / Math.sqrt(2), List.of(
                new PayloadExtent(0, 1, Math.sqrt(0.5)),
                new PayloadExtent(1, 3, cargoRadius),
                new PayloadExtent(3, 4, Math.sqrt(0.5))));
        assertEquals(deck / Math.sqrt(2), profile.rings().getFirst().radius(), 1e-9);
        assertEquals(maximumRadius, profile.radiusAt(1), 1e-9);
        assertEquals(maximumRadius, profile.radiusAt(4), 1e-9);
        assertEquals(tip, profile.height(), 1e-9);
    }

    @Test
    public void firstOverhangCanLimitTheFlareBeforeTheWidestLayer() {
        var profile = RevolvedProfile.fairing(2, List.of(new PayloadExtent(0, 0.5, 1.5),
                new PayloadExtent(0.5, 1, 2.5), new PayloadExtent(3, 4, 4)));
        assertEquals(new Ring(1.5, 4.25), profile.rings().get(1));
        assertEquals(2.75, profile.radiusAt(0.5), 1e-12);
        assertEquals(4.25, profile.radiusAt(4), 1e-12);
        var nose = profile.tessellateFairingNose();
        assertEquals(17, nose.rings().stream().filter(ring -> ring.y() >= 4).count());
        assertEquals(0, nose.rings().getLast().radius(), 0);
        assertEquals(nose.area(false) / 2, nose.samples(0, Math.PI, false).stream()
                .mapToDouble(RevolvedProfile.Sample::weight).sum(), 1e-9);
    }

    @Test
    public void overhangAtTheBaseProducesAFlatShoulder() {
        var profile = RevolvedProfile.fairing(2, List.of(new PayloadExtent(0, 2, 3)));
        assertEquals(List.of(new Ring(0, 2), new Ring(0, 3.25)), profile.rings().subList(0, 2));
        assertEquals(3.25, profile.radiusAt(0.5), 0);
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
