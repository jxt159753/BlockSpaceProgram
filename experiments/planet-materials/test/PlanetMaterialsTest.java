package io.github.jxt159753.blockspaceprogram.experiment;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.jxt159753.blockspaceprogram.assembly.ReferenceRocket;
import io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.experiment.RecipeTiers.*;
import static org.junit.Assert.*;

public class PlanetMaterialsTest {
    private static final Gson GSON = new Gson();
    private static final String LUNAR = "blockspaceprogram:moon";

    private record Mission(String body, double parking_altitude, List<ReferenceRocket.Stage> stages) {
        void check(RecipeTiers tiers) {
            for (var stage : stages) {
                tiers.verify(body, stage.engine());
                for (var block : stage.blocks().keySet()) tiers.verify(body, block);
            }
        }
    }

    @BeforeClass
    public static void initialize() {
        ShipStagingFixture.bootstrap();
    }

    private static List<Mission> missions() throws IOException {
        var list = new ArrayList<Mission>();
        for (String body : List.of("moon", "cinder", "rime")) {
            list.add(GSON.fromJson(read(DRAFT.resolve("missions/" + body + ".json")), Mission.class));
        }
        return list;
    }

    private static JsonObject table() throws IOException {
        return read(DRAFT.resolve("tiers.json"));
    }

    private static void inject(Map<String, JsonObject> recipes, String id) {
        recipes.get(id + ".json").getAsJsonArray("ingredients")
                .add(JsonParser.parseString("{\"tag\":\"pack_fixture:lunar_inputs\"}"));
    }

    @Test
    public void allReferencesUseEarlierMaterials() throws IOException {
        var recipes = recipes();
        if (Boolean.getBoolean("bsp.planetMaterials.inject")) inject(recipes, "vacuum_engine");
        var tiers = new RecipeTiers(table(), recipes);
        System.out.println("Recipes including overrides: " + recipes.size() + "; tiers: " + tiers.report());
        for (var mission : missions()) mission.check(tiers);
        assertEquals(0, tiers.require("blockspaceprogram:titanium_ingot").tier());
        assertEquals(0, tiers.require("blockspaceprogram:separator_tank").tier());
        assertEquals(0, tiers.require("blockspaceprogram:medium_engine").tier());
    }

    @Test
    public void lunarIngredientPreventsFirstLunarLandingAndNamesTheBlockingTemplate() throws IOException {
        var recipes = recipes();
        inject(recipes, "vacuum_engine");
        var tiers = new RecipeTiers(table(), recipes);
        var lander = missions().getFirst();
        var failure = assertThrows(IllegalArgumentException.class, () -> lander.check(tiers));
        assertTrue(failure.getMessage().contains(LUNAR));
        assertTrue(failure.getMessage().contains("blockspaceprogram:vacuum_engine <- #pack_fixture:lunar_inputs"
                + " <- pack_fixture:lunar_sample"));
        System.out.println("Expected failure: " + failure.getMessage());
    }

    @Test
    public void indirectRequirementsPropagateAndAlternativeSourcesCanLowerTheTier() throws IOException {
        var recipes = recipes();
        var tag = JsonParser.parseString("{\"tag\":\"pack_fixture:lunar_inputs\"}");
        recipes.get("fuel_tank.json").getAsJsonObject("key").add("I", tag);
        var tiers = new RecipeTiers(table(), recipes);
        assertEquals(1, tiers.require("blockspaceprogram:separator_tank").tier());
        var sources = table();
        sources.getAsJsonObject("sources").getAsJsonArray("pack_fixture:lunar_sample").add("minecraft:overworld");
        assertEquals(0, new RecipeTiers(sources, recipes).require("blockspaceprogram:separator_tank").tier());
        var alias = table();
        alias.getAsJsonObject("tags").getAsJsonArray("pack_fixture:lunar_inputs").add("minecraft:iron_ingot");
        assertEquals(0, new RecipeTiers(alias, recipes).require("blockspaceprogram:separator_tank").tier());
    }

    @Test
    public void aCycleWithoutASeedIsNotSilentlyAvailable() throws IOException {
        var recipes = recipes();
        recipes.get("fuel_tank.json").getAsJsonObject("key").add("I",
                JsonParser.parseString("{\"item\":\"blockspaceprogram:separator_tank\"}"));
        var failure = assertThrows(IllegalArgumentException.class, () -> new RecipeTiers(table(), recipes));
        assertTrue(failure.getMessage().contains("fuel_tank"));
    }

    @Test
    public void earlierTierStagesCoverTheRoundTripBudgetInTheVab() throws IOException {
        var tiers = new RecipeTiers(table(), recipes());
        var missions = missions();
        missions.sort(Comparator.comparingInt(mission -> tiers.tierOfBody(mission.body())));
        double previous = 0;
        for (var mission : missions) {
            mission.check(tiers);
            double budget = roundTrip(mission);
            assertTrue("Tier order: " + mission.body(), budget > previous);
            previous = budget;
            var stages = new ReferenceRocket(mission.stages()).performance();
            double available = stages.stream().mapToDouble(StagePerformance::deltaV).sum();
            assertTrue(mission.body(), available >= budget);
            assertTrue(stages.stream().allMatch(stage -> stage.thrustToWeight() > 1));
            System.out.printf(Locale.ROOT, "%s tier %d: budget %.2f m/s; VAB %.2f; margin %.2f; "
                    + "liftoff mass %.1f kg; TWR %.3f%n", mission.body(), tiers.tierOfBody(mission.body()),
                    budget, available, available - budget, stages.getFirst().wetMass(), stages.getFirst().thrustToWeight());
        }
    }

    private static double axis(JsonObject body) {
        return body.getAsJsonObject("orbit").getAsJsonObject("semi_major_axis").getAsJsonArray("far")
                .get(1).getAsDouble();
    }

    private static double mu(JsonObject body) {
        return body.get("gravitational_parameter").getAsDouble();
    }

    private static double impulse(double circular, double excess) {
        return Math.sqrt(2 * circular * circular + excess * excess) - circular;
    }

    /** Circular, coplanar, symmetric transfers. See README for the independent loss allowances. */
    private static double roundTrip(Mission mission) throws IOException {
        var system = ROOT.resolve("experiments/star-system/scales/A/data");
        var star = read(system.resolve("bsp_scale/celestial_body/star.json"));
        var home = read(system.resolve("minecraft/celestial_body/overworld.json"));
        boolean lunar = mission.body().equals(LUNAR);
        var target = lunar ? read(DATA.resolve("celestial_body/moon.json"))
                : read(EXPERIMENT.resolve("datapack/data/bsp_materials/celestial_body/"
                        + mission.body().split(":")[1] + ".json"));
        double parking = home.get("radius").getAsDouble() + 10_000;
        double originAxis = lunar ? parking : axis(home);
        double ratio = axis(target) / originAxis;
        double departureSpeed = Math.sqrt(mu(lunar ? home : star) / originAxis);
        double departureDelta = departureSpeed * Math.abs(Math.sqrt(2 * ratio / (1 + ratio)) - 1);
        double arrivalDelta = departureSpeed / Math.sqrt(ratio) * Math.abs(Math.sqrt(2 / (1 + ratio)) - 1);
        double depart = lunar ? departureDelta : impulse(Math.sqrt(mu(home) / parking), departureDelta);
        double radius = target.get("radius").getAsDouble();
        double targetParking = radius + mission.parking_altitude();
        double lowOrbit = Math.sqrt(mu(target) / targetParking);
        double capture = impulse(lowOrbit, arrivalDelta);
        double ascent = Math.sqrt(mu(target) / radius) * Math.sqrt(2 * targetParking / (radius + targetParking))
                + lowOrbit * (1 - Math.sqrt(2 * radius / (radius + targetParking)));
        System.out.printf(Locale.ROOT, "%s: departure %.3f, capture %.3f, surface %.3f m/s%n",
                mission.body(), depart, capture, ascent);
        return 1.1 * (1300 + 200 + 2 * (depart + capture + 1.4 * ascent));
    }
}
