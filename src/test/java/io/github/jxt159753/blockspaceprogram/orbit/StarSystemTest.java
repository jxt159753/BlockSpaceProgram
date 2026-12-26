package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.StarSystem.Shape;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystem.Spacing;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class StarSystemTest {
    private static final long[] BASELINE_SEEDS = {0, 53, Long.MIN_VALUE};
    // Captured on main at 51681fef, in spacing, shape and seed order.
    private static final List<OrbitElements> BASELINE = List.of(
            new OrbitElements(0x1.f2b237568ab28p17, 0, 0, 0, 0, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.ead5d85313d5ep17, 0, 0, 0, 0, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.c3b2628975f22p17, 0, 0, 0, 0, 0x1.348fa7a167482p2, 0),
            new OrbitElements(0x1.f2b1fe3f0642fp17, 0x1.5a7904e6684p-10, 0x1.5b090f00d4d32p-4,
                    0x1.561dc83c45316p-1, 0x1.0740417e41b42p1, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.eab09a8245515p17, 0x1.1a1003cf31365p-6, 0x1.6b35b888f5dp-5,
                    0x1.1bfcc22f38123p2, 0x1.57e1367ebd429p1, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.c38852848a68cp17, 0x1.387b4665b354dp-6, 0x1.f2139d33e2d56p-6,
                    0x1.3afe9700a11c1p-2, 0x1.e6e86f79ab749p0, 0x1.348fa7a167482p2, 0),
            new OrbitElements(0x1.7605a980e805ep18, 0, 0, 0, 0, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.7020623e4ee07p18, 0, 0, 0, 0, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.52c5c9e718759p18, 0, 0, 0, 0, 0x1.348fa7a167482p2, 0),
            new OrbitElements(0x1.76057eaf44b24p18, 0x1.5a7904e6684p-10, 0x1.5b090f00d4d32p-4,
                    0x1.561dc83c45316p-1, 0x1.0740417e41b42p1, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.700473e1b3fdp18, 0x1.1a1003cf31365p-6, 0x1.6b35b888f5dp-5,
                    0x1.1bfcc22f38123p2, 0x1.57e1367ebd429p1, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.52a63de367ce9p18, 0x1.387b4665b354dp-6, 0x1.f2139d33e2d56p-6,
                    0x1.3afe9700a11c1p-2, 0x1.e6e86f79ab749p0, 0x1.348fa7a167482p2, 0),
            new OrbitElements(0x1.1e21a980e805ep19, 0, 0, 0, 0, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.183c623e4ee07p19, 0, 0, 0, 0, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.f5c393ce30eb3p18, 0, 0, 0, 0, 0x1.348fa7a167482p2, 0),
            new OrbitElements(0x1.1e2188bf1e87dp19, 0x1.5a7904e6684p-10, 0x1.5b090f00d4d32p-4,
                    0x1.561dc83c45316p-1, 0x1.0740417e41b42p1, 0x1.5b0e2f2ebb7f5p1, 0),
            new OrbitElements(0x1.18271f09eae7dp19, 0x1.1a1003cf31365p-6, 0x1.6b35b888f5dp-5,
                    0x1.1bfcc22f38123p2, 0x1.57e1367ebd429p1, 0x1.413aac2c5800bp-6, 0),
            new OrbitElements(0x1.f594da3baf9fap18, 0x1.387b4665b354dp-6, 0x1.f2139d33e2d56p-6,
                    0x1.3afe9700a11c1p-2, 0x1.e6e86f79ab749p0, 0x1.348fa7a167482p2, 0));

    @Test
    public void reproducesMainMoonOrbitsExactly() {
        int index = 0;
        for (var spacing : Spacing.values()) {
            for (var shape : Shape.values()) {
                for (long seed : BASELINE_SEEDS) {
                    var actual = generate(spacing, shape, seed).body(OrbitalSystem.MOON).orbit().elements();
                    assertEquals(spacing + " " + shape + " " + seed, BASELINE.get(index++), actual);
                }
            }
        }
    }

    @Test
    public void samplesAllPresets() {
        for (Spacing spacing : Spacing.values()) {
            var range = CelestialBodyDefinition.builtIn().getLast().ranges().range(spacing);
            for (Shape shape : Shape.values()) {
                for (long seed = 0; seed < 1_000; seed++) {
                    var system = generate(spacing, shape, seed);
                    var again = generate(spacing, shape, seed);
                    for (var id : List.of(OrbitalSystem.MOTHER_PLANET, OrbitalSystem.RIME, OrbitalSystem.CINDER)) {
                        var planet = system.body(id).orbit();
                        var elements = planet.elements();
                        assertEquals(OrbitalSystem.STAR, planet.center());
                        assertEquals(planet, again.body(id).orbit());
                        assertTrue(elements.eccentricity() <= (shape == Shape.REGULAR ? 0 : 0.05));
                        assertTrue(elements.inclination() <= (shape == Shape.REGULAR ? 0 : Math.toRadians(5)));
                        assertTrue(elements.meanAnomalyAtEpoch() >= 0 && elements.meanAnomalyAtEpoch() < 2 * Math.PI);
                    }
                    assertEquals(77_000_000, system.body(OrbitalSystem.MOTHER_PLANET).orbit().elements().semiMajorAxis(), 1e-6);
                    assertEquals(115_500_000, system.body(OrbitalSystem.RIME).orbit().elements().semiMajorAxis(), 1e-6);
                    assertEquals(55_440_000, system.body(OrbitalSystem.CINDER).orbit().elements().semiMajorAxis(), 1e-6);
                    assertEquals(1_500_975, system.sphereOfInfluence(OrbitalSystem.MOTHER_PLANET), 1.0);
                    var moon = system.body(OrbitalSystem.MOON).orbit();
                    var orbit = moon.elements();
                    assertTrue(orbit.apoapsis() + system.sphereOfInfluence(OrbitalSystem.MOON)
                            < system.sphereOfInfluence(OrbitalSystem.MOTHER_PLANET));
                    assertEquals(moon, again.body(OrbitalSystem.MOON).orbit());
                    assertTrue(system.sphereOfInfluence(OrbitalSystem.MOON) > 12_000);
                    assertTrue(orbit.semiMajorAxis() >= range.min() && orbit.semiMajorAxis() <= range.max());
                    assertTrue(orbit.meanAnomalyAtEpoch() >= 0 && orbit.meanAnomalyAtEpoch() < 2 * Math.PI);
                    if (shape == Shape.REGULAR) {
                        assertEquals(0, orbit.eccentricity(), 0);
                        assertEquals(0, orbit.inclination(), 0);
                    } else {
                        assertTrue(orbit.eccentricity() >= 0 && orbit.eccentricity() <= 0.05);
                        assertTrue(orbit.inclination() >= 0 && orbit.inclination() <= Math.toRadians(5));
                        assertTrue(orbit.longitudeOfAscendingNode() >= 0 && orbit.longitudeOfAscendingNode() < 2 * Math.PI);
                        assertTrue(orbit.argumentOfPeriapsis() >= 0 && orbit.argumentOfPeriapsis() < 2 * Math.PI);
                    }
                    long minutes = Math.round(StarSystem.hohmannSeconds(system, moon) / 60);
                    assertTrue(switch (spacing) {
                        case NEAR -> minutes >= 15 && minutes <= 19;
                        case MEDIUM -> minutes >= 25 && minutes <= 31;
                        case FAR -> minutes >= 40 && minutes <= 54;
                    });
                }
            }
        }
    }

    @Test
    public void moonFitsInsideHomeSphereEvenAtTheFarPresetLimits() {
        var edge = OrbitElements.fromSemiMajorAxis(600_000, 0.05, Math.toRadians(5), 0, 0, 0, 0);
        var system = new StarSystem(Spacing.FAR, Shape.NATURAL, 456, Map.of(OrbitalSystem.MOON, edge))
                .createSystem(CelestialBodyDefinition.builtIn());
        assertEquals(edge, system.body(OrbitalSystem.MOON).orbit().elements());
        double extent = edge.apoapsis() + system.sphereOfInfluence(OrbitalSystem.MOON);
        assertEquals(710_192, extent, 1);
        assertTrue(extent < system.sphereOfInfluence(OrbitalSystem.MOTHER_PLANET));
    }

    @Test
    public void reproducesThePrototypeFromTheWorldSeed() {
        long seed = StarSystem.seedFromWorld(90_000_000_000_053L);
        assertEquals(-3_468_122_787_463_884_361L, seed);
        var expected = new OrbitElements(228476.2611270153, 0.0202712073756173, 0.047587784961617176,
                1.7175573403196582, 1.2254123308558649, 3.536671299755473, 0.0);
        assertEquals(expected, generate(Spacing.NEAR, Shape.NATURAL, seed).body(OrbitalSystem.MOON).orbit().elements());
    }

    public static OrbitalSystem farOrbit(boolean natural, long seed) {
        return generate(Spacing.FAR, natural ? Shape.NATURAL : Shape.REGULAR, seed);
    }

    private static OrbitalSystem generate(Spacing spacing, Shape shape, long seed) {
        return new StarSystem(spacing, shape, seed, Map.of()).createSystem(CelestialBodyDefinition.builtIn());
    }
}
