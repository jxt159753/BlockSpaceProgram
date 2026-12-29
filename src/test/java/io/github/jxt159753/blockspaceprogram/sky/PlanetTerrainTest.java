package io.github.jxt159753.blockspaceprogram.sky;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class PlanetTerrainTest {
    private static final Path RESOURCES = Path.of(System.getProperty("blockspaceprogram.projectDirectory"), "src/main/resources");

    private static RegistryAccess noise;

    @BeforeClass
    public static void loadWorldgen() throws IOException {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();

        var pack = new PackLocationInfo("planet_test", Component.empty(), PackSource.BUILT_IN, Optional.empty());
        var registries = Set.of(Registries.NOISE, Registries.DENSITY_FUNCTION, Registries.NOISE_SETTINGS);
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(
                ServerPacksSource.createVanillaPackSource(), new PathPackResources(pack, RESOURCES)))) {
            noise = RegistryDataLoader.load(resources, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
                    RegistryDataLoader.WORLDGEN_REGISTRIES.stream().filter(r -> registries.contains(r.key())).toList());
        }
    }

    @Test
    public void rimeGeneratesIceValleysAndPeaks() throws IOException {
        checkTerrain(OrbitalSystem.RIME);
    }

    @Test
    public void cinderGeneratesLavaBasinsAndPlateaus() throws IOException {
        checkTerrain(OrbitalSystem.CINDER);
    }

    private static void checkTerrain(ResourceLocation id) throws IOException {
        var generator = data("dimension/" + id.getPath()).getAsJsonObject("generator");
        assertEquals(id.toString(), generator.get("settings").getAsString());
        var source = generator.getAsJsonObject("biome_source");
        assertEquals("minecraft:multi_noise", source.get("type").getAsString());
        var climates = Climate.ParameterList.codec(Codec.STRING.fieldOf("biome"))
                .parse(JsonOps.INSTANCE, source.get("biomes")).getOrThrow();

        var tagged = checkPalette(id);
        var settings = noise.registryOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, id));
        assertFalse(settings.oreVeinsEnabled());
        var state = RandomState.create(settings, noise.lookupOrThrow(Registries.NOISE), 9045500456L);
        // Compare Y=256 (the surface map) and Y=64 (near the ground) using quart coordinates.
        var found = new HashSet<String>();
        var density = state.router().finalDensity();
        int highlands = 0;
        int lowlands = 0;
        for (int x = -2048; x < 2048; x += 32) {
            for (int z = -2048; z < 2048; z += 32) {
                var biome = climates.findValue(state.sampler().sample(x >> 2, 64, z >> 2));
                assertEquals(biome, climates.findValue(state.sampler().sample(x >> 2, 16, z >> 2)));
                found.add(biome);
                if (density.compute(new SinglePointContext(x, 120, z)) > 0) {
                    highlands++;
                }
                if (density.compute(new SinglePointContext(x, 69, z)) < 0) {
                    lowlands++;
                }
            }
        }
        assertEquals(tagged, found);
        // A few outlier columns should not count as a highland or a valley.
        assertTrue("Too few columns above Y=120: " + highlands, highlands > 100);
        assertTrue("Too few columns below Y=69: " + lowlands, lowlands > 100);
    }

    private static Set<String> checkPalette(ResourceLocation id) throws IOException {
        var palette = data("data_maps/worldgen/biome/surface_color").getAsJsonObject("values");
        var tagged = new HashSet<String>();
        data("tags/worldgen/biome/bodies/" + id.getPath()).getAsJsonArray("values")
                .forEach(entry -> tagged.add(entry.getAsString()));
        var colors = new HashSet<Integer>();
        for (var name : tagged) {
            var color = SurfaceColor.CODEC.parse(JsonOps.INSTANCE, palette.get(name)).getOrThrow();
            assertFalse(name, color.water());
            colors.add(color.rgb());
        }
        assertTrue(tagged.contains(id.toString()));
        assertTrue(tagged.size() >= 5);
        assertEquals(tagged.size(), colors.size());
        return tagged;
    }

    private static JsonObject data(String path) throws IOException {
        return JsonParser.parseString(Files.readString(RESOURCES.resolve("data/blockspaceprogram/" + path + ".json")))
                .getAsJsonObject();
    }
}
