package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TitaniumDataTest {
    private static final Path DATA = Path.of(System.getProperty("blockspaceprogram.projectDirectory"),
            "src/main/resources/data");

    @Test
    public void generatedOresHaveMatchingBlockItemAndMiningTags() throws IOException {
        var config = read("blockspaceprogram/worldgen/configured_feature/titanium_ore").getAsJsonObject("config");
        var ores = new HashSet<String>();
        for (var entry : config.getAsJsonArray("targets")) {
            var target = entry.getAsJsonObject();
            String ore = target.getAsJsonObject("state").get("Name").getAsString();
            ores.add(ore);
            String ground = switch (target.getAsJsonObject("target").get("tag").getAsString()) {
                case "minecraft:stone_ore_replaceables" -> "stone";
                case "minecraft:deepslate_ore_replaceables" -> "deepslate";
                default -> throw new AssertionError(target);
            };
            for (String registry : Set.of("block", "item")) {
                assertTrue(values("c/tags/" + registry + "/ores_in_ground/" + ground).contains(ore));
            }
        }
        assertEquals(Set.of("blockspaceprogram:titanium_ore", "blockspaceprogram:deepslate_titanium_ore"), ores);
        for (String registry : Set.of("block", "item")) {
            assertEquals(ores, values("c/tags/" + registry + "/ores/titanium"));
            assertTrue(values("c/tags/" + registry + "/ores").contains("#c:ores/titanium"));
        }
        assertTrue(values("minecraft/tags/block/needs_stone_tool").containsAll(ores));
        assertTrue(values("minecraft/tags/block/mineable/pickaxe").containsAll(ores));
    }

    @Test
    public void bothFurnacesAcceptCommonTagsAndProduceAnInterchangeableIngot() throws IOException {
        var ingots = values("c/tags/item/ingots/titanium");
        assertTrue(ingots.contains("blockspaceprogram:titanium_ingot"));
        assertTrue(values("c/tags/item/raw_materials/titanium").contains("blockspaceprogram:raw_titanium"));
        for (String furnace : Set.of("blasting", "smelting")) {
            var recipe = read("blockspaceprogram/recipe/titanium_" + furnace);
            var ingredients = recipe.getAsJsonArray("ingredient").asList().stream()
                    .map(entry -> entry.getAsJsonObject().get("tag").getAsString()).collect(Collectors.toSet());
            assertEquals(Set.of("c:raw_materials/titanium", "c:ores/titanium"), ingredients);
            assertTrue(ingots.contains(recipe.getAsJsonObject("result").get("id").getAsString()));
            assertEquals(0.7, recipe.get("experience").getAsDouble(), 1.0e-6);
            assertEquals(furnace.equals("blasting") ? 100 : 200, recipe.get("cookingtime").getAsInt());
        }
    }

    private static Set<String> values(String path) throws IOException {
        return read(path).getAsJsonArray("values").asList().stream()
                .map(JsonElement::getAsString).collect(Collectors.toSet());
    }

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(DATA.resolve(path + ".json"))).getAsJsonObject();
    }
}
