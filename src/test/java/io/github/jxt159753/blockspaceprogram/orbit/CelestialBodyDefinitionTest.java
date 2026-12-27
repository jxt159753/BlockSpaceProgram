package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;

public class CelestialBodyDefinitionTest {
    static final ResourceLocation TEST_MOON = ResourceLocation.parse("bsp_test:outer_moon");
    static final ResourceLocation TEST_DIMENSION = ResourceLocation.parse("bsp_test:unregistered_dimension");
    private static final CelestialBodyDefinition ROOT = CelestialBodyDefinition.builtIn().getFirst();
    private static final CelestialBodyDefinition HOME = CelestialBodyDefinition.builtIn().get(1);
    private static final CelestialBodyDefinition MOON = CelestialBodyDefinition.builtIn().getLast();
    private static final String SATELLITE = """
            {
              "parent": "%s",
              "radius": 1000,
              "gravitational_parameter": 3528000,
              "dimension": "%s",
              "rotation": {"period_seconds": 600},
              "orbit": {"semi_major_axis": {
                "near": [%d, %d], "medium": [%d, %d], "far": [%d, %d]
              }}
            }
            """;

    @Test
    public void readsBundledWorldWidthsAndRotations() {
        assertEquals(OrbitalSystem.STAR, ROOT.id());
        assertNull(ROOT.dimension());
        assertEquals(462_000, ROOT.radius(), 0);
        assertEquals(6.65e14, ROOT.gravitationalParameter(), 0);
        assertEquals(0.91, ROOT.star().color().green(), 1e-6);
        assertEquals(1, ROOT.star().brightness(), 0);
        assertEquals(OrbitalSystem.STAR, HOME.parent());
        assertEquals(OrbitalSystem.MOTHER_PLANET, HOME.dimension());
        assertEquals(377_088, HOME.worldWidth());
        assertEquals(1200, HOME.rotation().periodSeconds(), 0);
        assertEquals(75_392, MOON.worldWidth());
        assertTrue(MOON.rotation().tidallyLocked());
        var system = StarSystem.LEGACY.createSystem(CelestialBodyDefinition.builtIn());
        var rime = system.body(OrbitalSystem.RIME);
        var cinder = system.body(OrbitalSystem.CINDER);
        assertEquals(OrbitalSystem.RIME, rime.dimension());
        assertEquals(OrbitalSystem.CINDER, cinder.dimension());
        assertEquals(201_056, rime.worldWidth());
        assertEquals(282_736, cinder.worldWidth());
        assertEquals(1800, rime.rotation().periodSeconds(), 0);
        assertEquals(2100, cinder.rotation().periodSeconds(), 0);
        assertEquals(3.5, rime.gravitationalParameter() / (rime.radius() * rime.radius()), 1e-9);
        assertEquals(7.2, cinder.gravitationalParameter() / (cinder.radius() * cinder.radius()), 1e-9);
    }

    @Test
    public void rejectsDimensionsAndInvalidLightParametersOnStars() {
        var star = JsonParser.parseString("""
                {"radius": 1000, "gravitational_parameter": 3528000, "rotation": {"period_seconds": 600},
                 "star": {"color": [1, 0.5, 0], "brightness": 1}}
                """).getAsJsonObject();
        star.addProperty("dimension", TEST_DIMENSION.toString());
        assertInvalid("dimension", () -> CelestialBodyDefinition.parse(ROOT.id(), star));
        star.remove("dimension");
        var light = star.getAsJsonObject("star");
        light.addProperty("brightness", -1);
        assertInvalid("Invalid celestial body", () -> CelestialBodyDefinition.parse(ROOT.id(), star));
        light.addProperty("brightness", 1);
        light.add("color", JsonParser.parseString("[1, 0.5, 2]"));
        assertInvalid("Invalid celestial body", () -> CelestialBodyDefinition.parse(ROOT.id(), star));
    }

    @Test
    public void rejectsMissingRoot() {
        assertInvalid("root", () -> ordered(MOON));
    }

    @Test
    public void rejectsMultipleRoots() {
        var other = CelestialBodyDefinition.parse(TEST_MOON, JsonParser.parseString("""
                {"radius": 1000, "gravitational_parameter": 3528000, "rotation": {"period_seconds": 600}}
                """));
        assertInvalid("root", () -> ordered(ROOT, other));
    }

    @Test
    public void rejectsUnknownParent() {
        var orphan = satellite(TEST_MOON, ResourceLocation.parse("bsp_test:missing"), 900_000);
        assertInvalid("Unknown parent", () -> ordered(ROOT, orphan));
    }

    @Test
    public void rejectsCycleAlongsideRoot() {
        var other = ResourceLocation.parse("bsp_test:other");
        assertInvalid("cycle", () -> ordered(ROOT,
                satellite(TEST_MOON, other, 900_000), satellite(other, TEST_MOON, 900_000)));
    }

    @Test
    public void rejectsSatelliteWhoseSphereOfInfluenceEscapesParent() {
        var child = satellite(TEST_MOON, MOON.id(), 80_000);
        assertInvalid("Sphere of influence", () -> StarSystem.LEGACY.createSystem(ordered(child, MOON, HOME, ROOT)));
    }

    @Test
    public void usesBodyIdAndDimensionIndependently() {
        var system = StarSystem.LEGACY.createSystem(withTestMoon());
        assertNull(system.bodyInDimension(ROOT.id()));
        var satellite = system.body(TEST_MOON);
        assertEquals(TEST_DIMENSION, satellite.dimension());
        assertEquals(satellite, system.bodyInDimension(TEST_DIMENSION));
        assertNull(system.findBody(TEST_DIMENSION));
        assertNull(system.bodyInDimension(TEST_MOON));
        assertEquals(6_288, satellite.worldWidth());
        var meridian = PlanetFrame.primeMeridian(system, satellite, 150);
        assertEquals(0, meridian.x, 1e-12);
        assertEquals(1, meridian.y, 1e-12);
    }

    static List<CelestialBodyDefinition> withTestMoon() {
        return ordered(satellite(TEST_MOON, HOME.id(), 900_000), MOON, HOME, ROOT);
    }

    private static List<CelestialBodyDefinition> ordered(CelestialBodyDefinition... bodies) {
        var definitions = new HashMap<ResourceLocation, CelestialBodyDefinition>();
        for (var body : bodies) {
            definitions.put(body.id(), body);
        }
        return CelestialBodyDefinition.parentFirst(definitions);
    }

    private static CelestialBodyDefinition satellite(ResourceLocation id, ResourceLocation parent, int axis) {
        var json = SATELLITE.formatted(parent, TEST_DIMENSION, axis, axis, axis, axis, axis, axis);
        return CelestialBodyDefinition.parse(id, JsonParser.parseString(json));
    }

    private static void assertInvalid(String message, ThrowingRunnable operation) {
        var error = assertThrows(IllegalArgumentException.class, operation);
        assertTrue(error.getMessage(), error.getMessage().contains(message));
    }
}
