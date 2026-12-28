package io.github.jxt159753.blockspaceprogram.orbit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Optional data pack overrides for the first generation only. Empty fields inherit the server config. */
public record StarSystemSettings(String spacing, String shape, String seed) {
    public static final StarSystemSettings DEFAULT = new StarSystemSettings("", "", "");
    public static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "star_system.json");
    private static final Codec<StarSystemSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("orbit_spacing", "").forGetter(StarSystemSettings::spacing),
            Codec.STRING.optionalFieldOf("orbit_shape", "").forGetter(StarSystemSettings::shape),
            Codec.STRING.optionalFieldOf("seed", "").forGetter(StarSystemSettings::seed)
    ).apply(instance, StarSystemSettings::new));

    public StarSystemSettings {
        if (!spacing.isEmpty()) spacing = StarSystem.Spacing.parse(spacing).id();
        if (!shape.isEmpty()) shape = StarSystem.Shape.parse(shape).id();
        if (!seed.isEmpty()) seed = Long.toString(Long.parseLong(seed));
    }

    public static StarSystemSettings read(ResourceManager resources) {
        var file = resources.getResource(FILE);
        if (file.isEmpty()) return DEFAULT;
        try (var reader = file.get().openAsReader()) {
            return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow();
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Ignoring invalid star system settings in {}", file.get().sourcePackId(), error);
            return DEFAULT;
        }
    }

    public JsonObject json() {
        return CODEC.encodeStart(JsonOps.INSTANCE, this).getOrThrow().getAsJsonObject();
    }

    StarSystem resolve(StarSystemSettings defaults, long worldSeed) {
        String value = seed.isEmpty() ? defaults.seed : seed;
        return new StarSystem(StarSystem.Spacing.parse(spacing.isEmpty() ? defaults.spacing : spacing),
                StarSystem.Shape.parse(shape.isEmpty() ? defaults.shape : shape),
                value.isEmpty() ? StarSystem.seedFromWorld(worldSeed) : Long.parseLong(value), Map.of());
    }
}
