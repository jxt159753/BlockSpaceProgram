package io.github.jxt159753.blockspaceprogram.orbit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.jxt159753.blockspaceprogram.orbit.StarSystem.Spacing;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Snapshot of the selected packs before the new world's own overrides. All distances are in metres. */
public final class StarSystemEditor {
    private static final FileToIdConverter BODIES = FileToIdConverter.json("celestial_body");
    private static final FileToIdConverter FLIGHT = FileToIdConverter.json("ship_flight");
    private final List<CelestialBodyDefinition> definitions;
    private final Map<ResourceLocation, JsonObject> originals = new LinkedHashMap<>();
    private final Map<ResourceLocation, Planet> planets = new LinkedHashMap<>();
    private final Map<ResourceLocation, Double> handoffs = new LinkedHashMap<>();
    private final StarSystemSettings settings;

    public StarSystemEditor(ResourceManager resources) throws IOException {
        settings = StarSystemSettings.read(resources);
        definitions = CelestialBodyDefinition.read(resources);
        for (var id : List.of(OrbitalSystem.MOTHER_PLANET, OrbitalSystem.MOON, OrbitalSystem.RIME, OrbitalSystem.CINDER)) {
            var body = definition(id);
            if (body == null || body.dimension() == null || body.parent() == null) continue;
            var flight = FLIGHT.idToFile(body.dimension());
            if (resources.getResource(flight).isEmpty()) continue;
            read(resources, BODIES.idToFile(id));
            var profile = read(resources, flight);
            planets.put(id, new Planet(body.radius(), profile.get("surface_gravity").getAsDouble(), 0));
            if (profile.has("orbit_handoff")) {
                handoffs.put(id, profile.getAsJsonObject("orbit_handoff").get("ascent_altitude").getAsDouble());
            }
        }
    }

    private JsonObject read(ResourceManager resources, ResourceLocation file) throws IOException {
        try (var reader = resources.openAsReader(file)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            originals.put(file, json);
            return json;
        }
    }

    private CelestialBodyDefinition definition(ResourceLocation id) {
        return definitions.stream().filter(body -> body.id().equals(id)).findFirst().orElse(null);
    }

    public StarSystemSettings settings() {
        return settings;
    }

    public List<ResourceLocation> bodies() {
        return List.copyOf(planets.keySet());
    }

    public Planet planet(ResourceLocation id) {
        return planets.get(id);
    }

    public record Planet(double radius, double gravity, double fixedAxis) {
        boolean sameSurface(Planet other) {
            return radius == other.radius && gravity == other.gravity;
        }

        double mu() {
            return gravity * radius * radius;
        }

        public double escapeSpeed() {
            return Math.sqrt(2 * gravity * radius);
        }
    }

    public record Range(double min, double max) {}

    public Range periodSeconds(ResourceLocation id, String spacing, Map<ResourceLocation, Planet> edits) {
        var parent = definition(definition(id).parent());
        var edit = edits.get(parent.id());
        double mu = edit == null || edit.sameSurface(planet(parent.id())) ? parent.gravitationalParameter() : edit.mu();
        double axis = edits.getOrDefault(id, planet(id)).fixedAxis();
        var range = axis == 0 ? axisRange(id, spacing) : new Range(axis, axis);
        return new Range(OrbitElements.fromSemiMajorAxis(range.min(), 0, 0, 0, 0, 0, 0).period(mu),
                OrbitElements.fromSemiMajorAxis(range.max(), 0, 0, 0, 0, 0, 0).period(mu));
    }

    public Range axisRange(ResourceLocation id, String spacing) {
        var ranges = definition(id).ranges();
        if (!spacing.isEmpty()) {
            var range = ranges.range(Spacing.parse(spacing));
            return new Range(range.min(), range.max());
        }
        return new Range(Math.min(ranges.near().min(), Math.min(ranges.medium().min(), ranges.far().min())),
                Math.max(ranges.near().max(), Math.max(ranges.medium().max(), ranges.far().max())));
    }

    /** Only emit edited files. Preserve appearance, atmosphere, rotation and other packs' extension fields. */
    public Map<ResourceLocation, JsonObject> overrides(StarSystemSettings options, Map<ResourceLocation, Planet> edits,
                                                       boolean preserveWorldWidths) {
        var files = new LinkedHashMap<ResourceLocation, JsonObject>();
        if (!settings.equals(options)) files.put(StarSystemSettings.FILE, options.json());
        var updated = new ArrayList<CelestialBodyDefinition>();
        for (var body : definitions) {
            var id = body.id();
            var edit = edits.get(id);
            var original = planets.get(id);
            if (edit == null || edit.equals(original)) {
                updated.add(body);
                continue;
            }
            if (original == null || !Double.isFinite(edit.mu()) || !Double.isFinite(edit.fixedAxis())) {
                throw new IllegalArgumentException("Invalid planet: " + id);
            }
            var path = BODIES.idToFile(id);
            var json = originals.get(path).deepCopy();
            if (!edit.sameSurface(original)) {
                if (!(edit.radius() >= 1 && edit.gravity() > 0)) throw new IllegalArgumentException("Invalid surface");
                json.addProperty("radius", edit.radius());
                json.addProperty("gravitational_parameter", edit.mu());
                // Let the normal definition parser derive the new circumference in whole chunks.
                if (edit.radius() != original.radius()) {
                    if (preserveWorldWidths) json.addProperty("world_width", body.worldWidth());
                    else json.remove("world_width");
                }
                var flight = FLIGHT.idToFile(body.dimension());
                var profile = originals.get(flight).deepCopy();
                profile.addProperty("radius", edit.radius());
                profile.addProperty("surface_gravity", edit.gravity());
                files.put(flight, profile);
            }
            if (edit.fixedAxis() != 0) {
                var axes = json.getAsJsonObject("orbit").getAsJsonObject("semi_major_axis");
                for (var spacing : Spacing.values()) {
                    var pair = new JsonArray();
                    pair.add(edit.fixedAxis());
                    pair.add(edit.fixedAxis());
                    axes.add(spacing.id(), pair);
                }
            }
            files.put(path, json);
            updated.add(CelestialBodyDefinition.parse(id, json));
        }
        if (!files.isEmpty()) validate(updated, options);
        return files;
    }

    // Check the smallest possible parent sphere against both ends of each child's range. The world
    // seed and server defaults can still change after this screen closes.
    private void validate(List<CelestialBodyDefinition> bodies, StarSystemSettings options) {
        double e = options.shape().equals("regular") ? 0 : StarSystem.MAX_ECCENTRICITY;
        for (var spacing : Spacing.values()) {
            if (!options.spacing().isEmpty() && !spacing.id().equals(options.spacing())) continue;
            var system = new OrbitalSystem(bodies.getFirst().body(null));
            for (var body : bodies.subList(1, bodies.size())) {
                var range = body.ranges().range(spacing);
                var outer = OrbitElements.fromSemiMajorAxis(range.max(), e, 0, 0, 0, 0, 0);
                system.checkSatellite(body.body(outer));
                if (!Double.isFinite(outer.period(system.body(body.parent()).gravitationalParameter()))) {
                    throw new IllegalArgumentException("Non-finite orbital period: " + body.id());
                }
                system.addSatellite(body.body(OrbitElements.fromSemiMajorAxis(range.min(), e, 0, 0, 0, 0, 0)));
                if (system.sphereOfInfluence(body.id()) <= body.radius() + handoffs.getOrDefault(body.id(), 0.0)) {
                    throw new IllegalArgumentException("Handoff outside sphere of influence: " + body.id());
                }
            }
        }
    }
}
