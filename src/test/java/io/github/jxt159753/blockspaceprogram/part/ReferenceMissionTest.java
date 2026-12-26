package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.assembly.PartPose;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.ShipStagingFixture;
import io.github.jxt159753.blockspaceprogram.assembly.StagePerformance;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.BeforeClass;
import org.junit.Test;

public class ReferenceMissionTest {
    private static final Path ROOT = Path.of(System.getProperty("blockspaceprogram.projectDirectory"));
    private static final Path DATA = ROOT.resolve("src/main/resources/data");
    private static final ResourceLocation FUEL = ResourceLocation.parse("blockspaceprogram:fuel");

    @BeforeClass
    public static void bootstrap() {
        ShipStagingFixture.bootstrap();
    }

    @Test
    public void referenceShipsCoverRoundTrips() throws IOException {
        for (var body : List.of("moon", "rime", "cinder")) {
            checkBudget(body, 1);
        }
    }

    @Test
    public void cinderNeedsMoreThanEightyPercentOfItsFuel() {
        var error = assertThrows(AssertionError.class, () -> checkBudget("cinder", 0.8));
        assertTrue(error.getMessage(), error.getMessage().startsWith("cinder delta-v"));
    }

    private static void checkBudget(String body, double fill) throws IOException {
        var source = ROOT.resolve("src/test/resources/orbit/reference/" + body + ".json");
        var mission = new Gson().fromJson(Files.readString(source), Mission.class);
        var properties = data("blockspaceprogram/data_maps/block/part_properties").getAsJsonObject("values");
        assertEquals(2, mission.stages().size());
        var upper = stage(mission.stages().get(1), 1, properties, fill);
        var lower = stage(mission.stages().getFirst(), 0, properties, fill);
        var link = new ShipDesign.Link(new ShipDesign.Endpoint(0, -1, Direction.DOWN, Vec3.ZERO),
                new ShipDesign.Endpoint(1, -1, Direction.UP, Vec3.ZERO), true, true, 1);
        var performance = StagePerformance.calculate(new ShipDesign(List.of(upper, lower), List.of(link), 2));
        assertEquals(2, performance.size());
        double available = 0;
        for (var stage : performance) {
            assertTrue(body + " thrust-to-weight", stage.thrustToWeight() > 1);
            available += stage.deltaV();
            System.out.printf(Locale.ROOT, "%s %.0f%% %.1f kg, TWR %.3f, %.2f m/s, %.2f s%n",
                    body, fill * 100, stage.wetMass(), stage.thrustToWeight(), stage.deltaV(), stage.burnTime());
        }
        double required = budget(body, mission.parkingAltitude());
        System.out.printf(Locale.ROOT, "%s %.0f%% available %.2f m/s, required %.2f m/s%n",
                body, fill * 100, available, required);
        assertTrue(body + " delta-v " + available + " < " + required, available >= required);
    }

    // One node per propellant group. Reducing the fill leaves all dry tank mass aboard.
    private static ShipDesign.Node stage(Stage stage, int index, JsonObject properties, double fill) throws IOException {
        var engine = PartTemplate.CODEC.parse(JsonOps.INSTANCE,
                data("blockspaceprogram/part_template/" + stage.engine())).getOrThrow();
        double dry = engine.properties().mass();
        double fuel = engine.properties().fuelCapacity().getOrDefault(FUEL, 0.0);
        double charge = engine.properties().electricCapacity();
        for (var item : stage.blocks().entrySet()) {
            var block = BlockPartProperties.CODEC.parse(JsonOps.INSTANCE,
                    properties.get("blockspaceprogram:" + item.getKey())).getOrThrow();
            dry += item.getValue() * block.mass();
            fuel += item.getValue() * block.fuelCapacity().getOrDefault(FUEL, 0.0);
            charge += item.getValue() * block.electricCapacity();
        }
        var stats = new BlockPartProperties(dry, Map.of(FUEL, fill * fuel), 0, 0, 0, 0, 0, charge, 0, 0);
        var box = PartFixtures.box(engine.size());
        var part = new Part(box.size(), stats, box.centerOfMass(), box.inertia(), Set.of(PartType.ENGINE, PartType.FUEL_TANK),
                List.of(), engine.engines(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        return new ShipDesign.Node(part, PartPose.ROOT, index);
    }

    private static JsonObject data(String path) throws IOException {
        return JsonParser.parseString(Files.readString(DATA.resolve(path + ".json"))).getAsJsonObject();
    }

    private static double axis(JsonObject body) {
        return body.getAsJsonObject("orbit").getAsJsonObject("semi_major_axis").getAsJsonArray("far").get(1).getAsDouble();
    }

    private static double mu(JsonObject body) {
        return body.get("gravitational_parameter").getAsDouble();
    }

    private static double impulse(double circular, double excess) {
        return Math.sqrt(2 * circular * circular + excess * excess) - circular;
    }

    // Coplanar circular transfers. Use the most distant moon and the loss allowances in #664.
    private static double budget(String name, double altitude) throws IOException {
        var home = data("minecraft/celestial_body/overworld");
        var star = data("blockspaceprogram/celestial_body/star");
        var target = data("blockspaceprogram/celestial_body/" + name);
        boolean lunar = name.equals("moon");
        double parking = home.get("radius").getAsDouble() + 10_000;
        double start = lunar ? parking : axis(home);
        double ratio = axis(target) / start;
        double speed = Math.sqrt(mu(lunar ? home : star) / start);
        double out = speed * Math.abs(Math.sqrt(2 * ratio / (1 + ratio)) - 1);
        double in = speed / Math.sqrt(ratio) * Math.abs(Math.sqrt(2 / (1 + ratio)) - 1);
        double departure = lunar ? out : impulse(Math.sqrt(mu(home) / parking), out);
        double radius = target.get("radius").getAsDouble();
        double low = radius + altitude;
        double circular = Math.sqrt(mu(target) / low);
        double capture = impulse(circular, in);
        double ascent = Math.sqrt(mu(target) / radius) * Math.sqrt(2 * low / (radius + low))
                + circular * (1 - Math.sqrt(2 * radius / (radius + low)));
        System.out.printf(Locale.ROOT, "%s departure %.2f, capture %.2f, ascent %.2f m/s%n", name, departure, capture, ascent);
        return 1.1 * (1_300 + 200 + 2 * (departure + capture + 1.4 * ascent));
    }

    private record Mission(@SerializedName("parking_altitude") double parkingAltitude, List<Stage> stages) {}
    private record Stage(String engine, Map<String, Integer> blocks) {}
}
