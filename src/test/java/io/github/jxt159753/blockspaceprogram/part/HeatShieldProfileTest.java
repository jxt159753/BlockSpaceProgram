package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HeatShieldProfileTest {
    @Test
    public void capMeetsTheSkirtInsideTheOneMetreMarker() {
        for (double diameter : new double[]{1, 3, 4, 5, Math.sqrt(26), 90}) {
            var profile = HeatShieldProfile.create(diameter);
            var rings = profile.rings();
            assertTrue(HeatShieldProfile.valid(profile));
            assertTrue(rings.size() <= RevolvedProfile.MAX_RINGS);
            assertEquals(new Ring(0, 0), rings.getFirst());
            assertEquals(new Ring(Math.min(0.5, 0.12 * diameter), diameter / 2), rings.get(rings.size() - 2));
            assertEquals(new Ring(1, diameter / 2), rings.getLast());
            for (int i = 1; i < rings.size(); i++) {
                assertTrue(rings.get(i).radius() >= rings.get(i - 1).radius());
                assertTrue(rings.get(i).y() > rings.get(i - 1).y());
            }
            double area = profile.area(false);
            var samples = profile.samples(0, 2 * Math.PI, false);
            assertEquals(area, samples.stream().mapToDouble(RevolvedProfile.Sample::weight).sum(), 1e-8);
            if (diameter == 1 || diameter == 3) {
                assertEquals(diameter == 1 ? 55 : 200, area * 15, diameter == 1 ? 4 : 12);
            }
        }
        assertFalse(HeatShieldProfile.valid(HeatShieldProfile.plate()));
        assertFalse(HeatShieldProfile.valid(new RevolvedProfile(List.of(new Ring(0, 1), new Ring(1, 1)))));
    }

    @Test
    public void longOrInvalidFootprintsCannotOverflowTheLimit() {
        assertTrue(HeatShieldProfile.fits(90, 8192));
        assertFalse(HeatShieldProfile.fits(90.01, 8192));
        assertTrue(HeatShieldProfile.fits(46340, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(46341, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(Double.MAX_VALUE, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(Double.POSITIVE_INFINITY, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(Double.NaN, Integer.MAX_VALUE));
        assertFalse(HeatShieldProfile.fits(0, Integer.MAX_VALUE));
    }

    @Test
    public void materialsKeepThePreviousImpactThresholdsUnlessOverridden() {
        for (var kind : Kind.values()) {
            var codec = ShellMaterial.codec(kind.defaults());
            var defaults = codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{}")).getOrThrow();
            assertEquals(kind == Kind.HEAT_SHIELD ? 10 : kind == Kind.TANK ? 6 : Double.POSITIVE_INFINITY,
                    defaults.impactResistance(), 0);
            var custom = codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"impact_resistance\": 17}")).getOrThrow();
            assertEquals(17, custom.impactResistance(), 0);
            assertTrue(codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"impact_resistance\": -1}")).isError());
        }
        var material = Kind.HEAT_SHIELD.defaults();
        assertEquals(15, material.surfaceDensity(), 0);
        assertEquals(1600, material.heatResistance(), 0);
        assertEquals(1, material.dragCoefficient(), 0);
    }
}
