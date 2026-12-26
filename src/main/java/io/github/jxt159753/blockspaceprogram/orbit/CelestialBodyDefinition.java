package io.github.jxt159753.blockspaceprogram.orbit;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody.Rotation;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody.Star;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

record CelestialBodyDefinition(ResourceLocation id, @Nullable ResourceLocation parent, @Nullable ResourceLocation dimension,
                               double radius, double gravitationalParameter, Rotation rotation, int worldWidth,
                               @Nullable OrbitalRanges ranges, @Nullable Star star) {
    private static final FileToIdConverter FILES = FileToIdConverter.json("celestial_body");

    static List<CelestialBodyDefinition> read(ResourceManager resources) {
        var definitions = new HashMap<ResourceLocation, CelestialBodyDefinition>();
        FILES.listMatchingResources(resources).forEach((file, resource) -> {
            var id = FILES.fileToId(file);
            try (var reader = resource.openAsReader()) {
                definitions.put(id, parse(id, JsonParser.parseReader(reader)));
            } catch (IOException | JsonParseException error) {
                throw new IllegalArgumentException("Could not read celestial body " + id, error);
            }
        });
        return parentFirst(definitions);
    }

    static CelestialBodyDefinition parse(ResourceLocation id, JsonElement json) {
        var fields = Fields.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(error -> new IllegalArgumentException("Invalid celestial body " + id + ": " + error));
        var parent = fields.parent().orElse(null);
        var ranges = fields.ranges().orElse(null);
        if ((parent == null) != (ranges == null)) {
            throw new IllegalArgumentException("Only bodies with a parent require orbital ranges: " + id);
        }
        if (parent == null && fields.rotation().tidallyLocked()) {
            throw new IllegalArgumentException("A tidally locked body requires a parent: " + id);
        }
        int width = fields.worldWidth().orElseGet(() -> defaultWorldWidth(fields.radius(), id));
        var star = fields.star().orElse(null);
        if (star != null && fields.dimension().isPresent()) {
            throw new IllegalArgumentException("A star cannot have a dimension: " + id);
        }
        return new CelestialBodyDefinition(id, parent, star == null ? fields.dimension().orElse(id) : null, fields.radius(),
                fields.gravitationalParameter(), fields.rotation(), width, ranges, star);
    }

    private static int defaultWorldWidth(double radius, ResourceLocation id) {
        double width = Math.round(2 * Math.PI * radius / 16) * 16.0;
        if (width < 1 || width > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Specify a positive world width in blocks for " + id);
        }
        return (int) width;
    }

    static List<CelestialBodyDefinition> parentFirst(Map<ResourceLocation, CelestialBodyDefinition> definitions) {
        var roots = definitions.values().stream().filter(body -> body.parent() == null).toList();
        if (roots.size() != 1) {
            throw new IllegalArgumentException("Expected exactly one root celestial body, found " + roots.size());
        }
        var children = new HashMap<ResourceLocation, List<CelestialBodyDefinition>>();
        for (var id : definitions.keySet().stream().sorted().toList()) {
            var body = definitions.get(id);
            if (body.parent() != null) {
                if (!definitions.containsKey(body.parent())) {
                    throw new IllegalArgumentException("Unknown parent " + body.parent() + " for " + body.id());
                }
                children.computeIfAbsent(body.parent(), ignored -> new ArrayList<>()).add(body);
            }
        }
        var ordered = new ArrayList<>(roots);
        for (int i = 0; i < ordered.size(); i++) {
            ordered.addAll(children.getOrDefault(ordered.get(i).id(), List.of()));
        }
        if (ordered.size() != definitions.size()) {
            throw new IllegalArgumentException("Celestial body parents form a cycle");
        }
        return List.copyOf(ordered);
    }

    CelestialBody body(@Nullable OrbitElements elements) {
        return new CelestialBody(id, dimension, radius, gravitationalParameter, rotation, worldWidth,
                elements == null ? null : new Orbit(parent, elements), star);
    }

    static List<CelestialBodyDefinition> builtIn() {
        return BuiltIn.BODIES;
    }

    private static CelestialBodyDefinition readBundled(ResourceLocation id) {
        var file = FILES.idToFile(id);
        var path = "/data/" + file.getNamespace() + "/" + file.getPath();
        try (var stream = CelestialBodyDefinition.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled celestial body " + path);
            }
            Reader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return parse(id, JsonParser.parseReader(reader));
        } catch (IOException error) {
            throw new IllegalStateException("Could not read bundled celestial body " + path, error);
        }
    }

    private static final class BuiltIn {
        private static final List<CelestialBodyDefinition> BODIES =
                List.of(readBundled(OrbitalSystem.STAR), readBundled(OrbitalSystem.MOTHER_PLANET),
                        readBundled(OrbitalSystem.CINDER), readBundled(OrbitalSystem.RIME),
                        readBundled(OrbitalSystem.MOON));
    }

    private record Fields(Optional<ResourceLocation> parent, double radius, double gravitationalParameter,
                          Optional<ResourceLocation> dimension, Rotation rotation, Optional<Integer> worldWidth,
                          Optional<OrbitalRanges> ranges, Optional<Star> star) {
        private static final Codec<Fields> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.optionalFieldOf("parent").forGetter(Fields::parent),
                CelestialBody.POSITIVE.fieldOf("radius").forGetter(Fields::radius),
                CelestialBody.POSITIVE.fieldOf("gravitational_parameter").forGetter(Fields::gravitationalParameter),
                ResourceLocation.CODEC.optionalFieldOf("dimension").forGetter(Fields::dimension),
                Rotation.CODEC.fieldOf("rotation").forGetter(Fields::rotation),
                CelestialBody.WORLD_WIDTH.optionalFieldOf("world_width").forGetter(Fields::worldWidth),
                OrbitalRanges.CODEC.fieldOf("semi_major_axis").codec()
                        .optionalFieldOf("orbit").forGetter(Fields::ranges),
                Star.CODEC.optionalFieldOf("star").forGetter(Fields::star)
        ).apply(instance, Fields::new));
    }

    record OrbitalRanges(AxisRange near, AxisRange medium, AxisRange far) {
        private static final Codec<OrbitalRanges> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                AxisRange.CODEC.fieldOf("near").forGetter(OrbitalRanges::near),
                AxisRange.CODEC.fieldOf("medium").forGetter(OrbitalRanges::medium),
                AxisRange.CODEC.fieldOf("far").forGetter(OrbitalRanges::far)
        ).apply(instance, OrbitalRanges::new));

        AxisRange range(StarSystem.Spacing spacing) {
            return switch (spacing) {
                case NEAR -> near;
                case MEDIUM -> medium;
                case FAR -> far;
            };
        }
    }

    record AxisRange(double min, double max) {
        private static final Codec<AxisRange> CODEC = CelestialBody.POSITIVE.listOf(2, 2).comapFlatMap(values ->
                values.getFirst() <= values.getLast()
                        ? DataResult.success(new AxisRange(values.getFirst(), values.getLast()))
                        : DataResult.error(() -> "Expected a nondecreasing semi-major axis range"),
                range -> List.of(range.min(), range.max()));
    }
}
