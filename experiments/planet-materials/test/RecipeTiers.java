package io.github.jxt159753.blockspaceprogram.experiment;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Compute the least reachable tier. Recipes are AND gates, tags and alternate recipes are OR gates. */
final class RecipeTiers {
    static final Path ROOT = Path.of(System.getProperty("blockspaceprogram.projectDirectory"));
    static final Path EXPERIMENT = ROOT.resolve("experiments/planet-materials");
    static final Path DRAFT = EXPERIMENT.resolve("draft");
    static final Path DATA = ROOT.resolve("src/main/resources/data/blockspaceprogram");
    private static final String PREFIX = "blockspaceprogram:";
    private final Map<String, Trace> known = new TreeMap<>();
    private final List<Rule> rules = new ArrayList<>();
    private final JsonObject bodies;

    private record Rule(String output, List<List<String>> ingredients) {}
    record Trace(int tier, String path) {}

    static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    static Map<String, JsonObject> recipes() throws IOException {
        var files = new TreeMap<String, JsonObject>();
        for (var folder : List.of(DATA.resolve("recipe"), DRAFT.resolve("recipe"))) {
            try (var entries = Files.list(folder)) {
                for (var file : entries.filter(path -> path.toString().endsWith(".json")).toList()) {
                    files.put(file.getFileName().toString(), read(file));
                }
            }
        }
        return files;
    }

    RecipeTiers(JsonObject table, Map<String, JsonObject> recipes) {
        bodies = table.getAsJsonObject("bodies");
        table.getAsJsonObject("sources").entrySet().forEach(source -> {
            for (var body : source.getValue().getAsJsonArray()) {
                offer(source.getKey(), new Trace(tierOfBody(body.getAsString()), source.getKey()));
            }
        });
        table.getAsJsonObject("tags").entrySet().forEach(tag -> {
            var options = new ArrayList<String>();
            for (var item : tag.getValue().getAsJsonArray()) options.add(item.getAsString());
            rules.add(new Rule("#" + tag.getKey(), List.of(options)));
        });
        recipes.values().forEach(recipe -> rules.add(parse(recipe)));
        // Start with known materials only. Cycles without an external source never become reachable.
        boolean changed;
        do {
            changed = false;
            for (var rule : rules) {
                Trace highest = null;
                for (var options : rule.ingredients()) {
                    Trace best = options.stream().map(this::lookup).filter(java.util.Objects::nonNull)
                            .min(Comparator.comparingInt(Trace::tier)).orElse(null);
                    if (best == null) {
                        highest = null;
                        break;
                    }
                    if (highest == null || best.tier() > highest.tier()) highest = best;
                }
                if (highest != null) {
                    changed |= offer(rule.output(), new Trace(highest.tier(), rule.output() + " <- " + highest.path()));
                }
            }
        } while (changed);
        for (var rule : rules) require(rule.output());
    }

    private boolean offer(String id, Trace candidate) {
        var previous = known.get(id);
        if (previous != null && previous.tier() <= candidate.tier()) return false;
        known.put(id, candidate);
        return true;
    }

    private Trace lookup(String id) {
        if (id.startsWith("minecraft:") || id.startsWith("#minecraft:")) return new Trace(0, id);
        return known.get(id);
    }

    Trace require(String id) {
        Trace trace = lookup(id);
        if (trace == null) throw new IllegalArgumentException("Unknown material or dependency cycle: " + id);
        return trace;
    }

    int tierOfBody(String body) {
        if (!bodies.has(body)) throw new IllegalArgumentException("Unlisted body " + body);
        return bodies.get(body).getAsInt();
    }

    Map<String, Integer> report() {
        var report = new LinkedHashMap<String, Integer>();
        known.forEach((id, trace) -> report.put(id, trace.tier()));
        return report;
    }

    void verify(String body, String name) {
        var trace = require(name.contains(":") ? name : PREFIX + name);
        if (trace.tier() >= tierOfBody(body)) {
            throw new IllegalArgumentException(body + " requires lower than tier " + tierOfBody(body)
                    + ", found tier " + trace.tier() + " for " + trace.path());
        }
    }

    private static Rule parse(JsonObject recipe) {
        String type = recipe.get("type").getAsString();
        var required = new ArrayList<List<String>>();
        switch (type) {
            case "minecraft:crafting_shaped" -> recipe.getAsJsonObject("key").entrySet()
                    .forEach(entry -> required.add(options(entry.getValue())));
            case "minecraft:crafting_shapeless", "blockspaceprogram:part_template" ->
                    recipe.getAsJsonArray("ingredients").forEach(item -> required.add(options(item)));
            case "minecraft:smelting", "minecraft:blasting" -> required.add(options(recipe.get("ingredient")));
            default -> throw new IllegalArgumentException("Unsupported recipe type: " + type);
        }
        String output = recipe.has("template") ? recipe.get("template").getAsString()
                : recipe.getAsJsonObject("result").get("id").getAsString();
        return new Rule(output, required);
    }

    private static List<String> options(JsonElement element) {
        if (element.isJsonArray()) {
            var choices = new ArrayList<String>();
            for (var option : element.getAsJsonArray()) choices.addAll(options(option));
            return choices;
        }
        var input = element.getAsJsonObject();
        if (input.has("item")) return List.of(input.get("item").getAsString());
        if (input.has("tag")) return List.of("#" + input.get("tag").getAsString());
        throw new IllegalArgumentException("Unsupported ingredient: " + input);
    }
}
