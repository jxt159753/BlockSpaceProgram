package io.github.jxt159753.blockspaceprogram.orbit;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

/** Immutable world-generation settings and the orbit elements keyed by body ID. */
record StarSystem(Spacing spacing, Shape shape, long seed, Map<ResourceLocation, OrbitElements> orbits) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double TAU = 2 * Math.PI;
    static final double MAX_ECCENTRICITY = 0.05;
    // FNV-1a of the UTF-8 identifier blockspaceprogram:star_system.
    private static final long WORLD_SEED_SALT = 0xcfde9169ddc0b182L;
    private static final long MOON_SEED_SALT = bodySeedSalt(OrbitalSystem.MOON);
    static final StarSystem LEGACY = new StarSystem(Spacing.MEDIUM, Shape.REGULAR, 0,
            Map.of(OrbitalSystem.MOON, OrbitalSystem.LEGACY_MOON_ORBIT));
    static final Codec<StarSystem> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.xmap(Spacing::parse, Spacing::id).fieldOf("orbit_spacing").forGetter(StarSystem::spacing),
            Codec.STRING.xmap(Shape::parse, Shape::id).fieldOf("orbit_shape").forGetter(StarSystem::shape),
            Codec.LONG.fieldOf("seed").forGetter(StarSystem::seed),
            Codec.unboundedMap(ResourceLocation.CODEC, OrbitElements.CODEC).optionalFieldOf("orbits", Map.of())
                    .forGetter(StarSystem::orbits)
    ).apply(instance, StarSystem::new));

    StarSystem {
        orbits = Map.copyOf(orbits);
    }

    static long seedFromWorld(long seed) {
        return seed ^ WORLD_SEED_SALT;
    }

    static StarSystem forNewWorld(long worldSeed, ResourceManager resources) {
        var defaults = new StarSystemSettings(ShipServerConfig.starSystemSpacing(), ShipServerConfig.starSystemShape(),
                ShipServerConfig.starSystemSeed());
        return StarSystemSettings.read(resources).resolve(defaults, worldSeed);
    }

    /** The definitions are ordered with each parent before its children. */
    OrbitalSystem createSystem(List<CelestialBodyDefinition> definitions) {
        var system = new OrbitalSystem(definitions.getFirst().body(null));
        for (var definition : definitions.subList(1, definitions.size())) {
            var stored = orbits.get(definition.id());
            if (stored != null) {
                try {
                    system.addSatellite(definition.body(stored));
                    continue;
                } catch (IllegalArgumentException error) {
                    LOGGER.warn("Regenerating saved orbit for {}: {}", definition.id(), error.getMessage());
                }
            }
            generateSatellite(system, definition);
        }
        return system;
    }

    StarSystem withOrbits(OrbitalSystem system) {
        var elements = new LinkedHashMap<ResourceLocation, OrbitElements>();
        for (var body : system.bodies()) {
            if (body.orbit() != null) {
                elements.put(body.id(), body.orbit().elements());
            }
        }
        return new StarSystem(spacing, shape, seed, elements);
    }

    private void generateSatellite(OrbitalSystem system, CelestialBodyDefinition definition) {
        // Each body can be regenerated independently. The built-in Moon retains the original seed.
        var random = new SplittableRandom(seed ^ bodySeedSalt(definition.id()) ^ MOON_SEED_SALT);
        var range = definition.ranges().range(spacing);
        for (int attempt = 1; ; attempt++) {
            double axis = range.min() == range.max() ? range.min() : random.nextDouble(range.min(), range.max());
            double phase = random.nextDouble(TAU);
            var elements = shape == Shape.NATURAL
                    ? OrbitElements.fromSemiMajorAxis(axis, random.nextDouble(MAX_ECCENTRICITY), random.nextDouble(Math.toRadians(5)),
                            random.nextDouble(TAU), random.nextDouble(TAU), phase, 0)
                    : OrbitElements.fromSemiMajorAxis(axis, 0, 0, 0, 0, phase, 0);
            try {
                system.addSatellite(definition.body(elements));
                return;
            } catch (IllegalArgumentException exception) {
                if (attempt == 100) {
                    throw exception;
                }
            }
        }
    }

    private static long bodySeedSalt(ResourceLocation id) {
        long hash = 0xcbf29ce484222325L;
        for (byte value : id.toString().getBytes(StandardCharsets.UTF_8)) {
            hash = (hash ^ Byte.toUnsignedInt(value)) * 0x100000001b3L;
        }
        return hash;
    }

    static double hohmannSeconds(OrbitalSystem system, Orbit orbit) {
        var parent = system.body(orbit.center());
        double transferAxis = (parent.radius() + 10_000 + orbit.elements().semiMajorAxis()) / 2;
        return OrbitalPlanner.hohmannTransferSeconds(transferAxis, parent.gravitationalParameter());
    }

    enum Spacing {
        NEAR, MEDIUM, FAR;

        static Spacing parse(String id) {
            return valueOf(id.toUpperCase(Locale.ROOT));
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    enum Shape {
        REGULAR, NATURAL;

        static Shape parse(String id) {
            return valueOf(id.toUpperCase(Locale.ROOT));
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
