package io.github.jxt159753.blockspaceprogram.orbit;

import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOON;
import static io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem.MOTHER_PLANET;
import static io.github.jxt159753.blockspaceprogram.orbit.StarSystemSettings.DEFAULT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.orbit.StarSystemEditor.Planet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class StarSystemEditorTest {
    private static final ResourceLocation HOME_BODY = ResourceLocation.parse("minecraft:celestial_body/overworld.json");
    private static final ResourceLocation MOON_FLIGHT = ResourceLocation.parse("blockspaceprogram:ship_flight/moon.json");
    private static final StarSystemSettings CONFIG = new StarSystemSettings("far", "regular", "15");
    @Rule public final TemporaryFolder world = new TemporaryFolder();

    private MultiPackResourceManager resources() {
        var base = new PackLocationInfo("base", Component.empty(), PackSource.DEFAULT, Optional.empty());
        var pack = new PackLocationInfo("world", Component.empty(), PackSource.WORLD, Optional.empty());
        return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(
                new PathPackResources(base, Path.of(System.getProperty("blockspaceprogram.projectDirectory"), "src/main/resources")),
                new PathPackResources(pack, world.getRoot().toPath())));
    }

    @Test
    public void unchangedSettingsLeaveTheWorldAndServerDefaultsAlone() throws IOException {
        try (var resources = resources()) {
            var editor = new StarSystemEditor(resources);
            assertEquals(DEFAULT, editor.settings());
            assertEquals(4, editor.bodies().size());
            assertTrue(editor.overrides(DEFAULT, Map.of(MOON, editor.planet(MOON)), false).isEmpty());
            assertEquals(new StarSystemEditor.Range(220_000, 260_000), editor.axisRange(MOON, "near"));
        }
        assertEquals(StarSystem.Spacing.FAR, DEFAULT.resolve(CONFIG, 123).spacing());
        assertEquals(15, DEFAULT.resolve(CONFIG, 123).seed());
        var partial = new StarSystemSettings("", "natural", "").resolve(CONFIG, 123);
        assertEquals(StarSystem.Spacing.FAR, partial.spacing());
        assertEquals(StarSystem.Shape.NATURAL, partial.shape());
        assertEquals(15, partial.seed());
        var custom = new StarSystemSettings("near", "natural", "");
        var generated = custom.resolve(new StarSystemSettings("medium", "regular", ""), 345);
        assertEquals(StarSystem.seedFromWorld(345), generated.seed());
        assertEquals(StarSystem.Spacing.NEAR, generated.spacing());
        assertEquals(StarSystem.Shape.NATURAL, generated.shape());
    }

    @Test
    public void editedFilesRoundTripThroughTheActualDefinitionAndOrbitLoaders() throws IOException {
        var settings = new StarSystemSettings("near", "natural", Long.toString(Long.MIN_VALUE));
        var edits = Map.of(MOTHER_PLANET, new Planet(65_000, 8.5, 0), MOON, new Planet(13_000, 1.8, 245_000));
        StarSystemEditor.Range preview;
        try (var resources = resources()) {
            var editor = new StarSystemEditor(resources);
            preview = editor.periodSeconds(MOON, settings.spacing(), edits);
            assertEquals(preview.min(), preview.max(), 0);
            assertEquals(67.0, preview.min() / 60, 0.05);
            assertEquals(216, Math.round(edits.get(MOON).escapeSpeed()));
            var changes = editor.overrides(settings, edits, false);
            assertEquals(5, changes.size());
            assertFalse(changes.get(HOME_BODY).has("world_width"));
            var moon = changes.get(MOON_FLIGHT);
            assertEquals(13_000, moon.get("radius").getAsDouble(), 0);
            assertEquals(1.8, moon.get("surface_gravity").getAsDouble(), 0);
            assertTrue(moon.has("appearance"));
            assertTrue(moon.has("orbit_handoff"));
            for (var entry : changes.entrySet()) {
                var file = entry.getKey();
                Path path = world.getRoot().toPath().resolve("data").resolve(file.getNamespace()).resolve(file.getPath());
                Files.createDirectories(path.getParent());
                Files.writeString(path, entry.getValue().toString());
            }
            assertEquals(new Planet(12_000, 1.6, 0), editor.planet(MOON));
        }
        try (var resources = resources()) {
            var saved = StarSystemSettings.read(resources);
            assertEquals(settings, saved);
            var profile = saved.resolve(CONFIG, 123);
            var system = profile.createSystem(CelestialBodyDefinition.read(resources));
            assertEquals(Long.MIN_VALUE, profile.seed());
            assertEquals(408_400, system.body(MOTHER_PLANET).worldWidth());
            assertEquals(65_000 * 65_000.0 * 8.5, system.body(MOTHER_PLANET).gravitationalParameter(), 0);
            assertEquals(13_000 * 13_000.0 * 1.8, system.body(MOON).gravitationalParameter(), 0);
            assertEquals(245_000, system.body(MOON).orbit().elements().semiMajorAxis(), 1e-6);
            assertEquals(preview.min(), system.body(MOON).orbit().elements()
                    .period(system.body(MOTHER_PLANET).gravitationalParameter()), 1e-9);
            assertTrue(system.body(MOON).orbit().elements().eccentricity() > 0);
            assertTrue(system.body(MOON).rotation().tidallyLocked());
        }
    }

    @Test
    public void automaticPreviewCoversGeneratedOrbitsAndInvalidOptionsFallBackToConfig() throws IOException {
        Path systemFile = world.getRoot().toPath().resolve("data/blockspaceprogram/star_system.json");
        Files.createDirectories(systemFile.getParent());
        Files.writeString(systemFile, "{\"orbit_spacing\":\"unknown\"}");
        try (var resources = resources()) {
            var editor = new StarSystemEditor(resources);
            assertEquals(DEFAULT, editor.settings());
            var preview = editor.periodSeconds(MOON, "", Map.of());
            var system = editor.settings().resolve(CONFIG, 123).createSystem(CelestialBodyDefinition.read(resources));
            double actual = system.body(MOON).orbit().elements().period(system.body(MOTHER_PLANET).gravitationalParameter());
            assertTrue(preview.min() < actual && actual < preview.max());
            assertTrue(editor.periodSeconds(MOON, "near", Map.of()).max() < actual);
        }
    }

    @Test
    public void preservesWrappingAndOnlyOverridesTheFilesThatChanged() throws IOException {
        try (var resources = resources()) {
            var editor = new StarSystemEditor(resources);
            var edited = editor.overrides(DEFAULT, Map.of(MOTHER_PLANET, new Planet(61_000, 9.8, 0)), true);
            assertEquals(377_088, edited.get(HOME_BODY).get("world_width").getAsInt());
            var orbitOnly = editor.overrides(DEFAULT, Map.of(MOON, new Planet(12_000, 1.6, 290_000)), false);
            assertEquals(1, orbitOnly.size());
            assertFalse(orbitOnly.containsKey(MOON_FLIGHT));
            assertEquals(1, editor.overrides(CONFIG, Map.of(), false).size());
        }
    }

    @Test
    public void rejectsBadSeedsSurfacesAndUnreachableOrbits() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> new StarSystemSettings("", "", "9223372036854775808"));
        try (var resources = resources()) {
            var editor = new StarSystemEditor(resources);
            var huge = new Planet(60_000, 9.8, 1e250);
            assertThrows(IllegalArgumentException.class, () -> editor.overrides(DEFAULT, Map.of(MOTHER_PLANET, huge), false));
            for (var moon : List.of(new Planet(0, 1.6, 0), new Planet(12_000, Double.NaN, 0),
                    new Planet(12_000, 1.6, 60_000), new Planet(12_000, 1.6, 1_500_000),
                    new Planet(12_000, 1.6, 95_000))) {
                assertThrows(IllegalArgumentException.class, () -> editor.overrides(DEFAULT, Map.of(MOON, moon), false));
            }
        }
    }
}
