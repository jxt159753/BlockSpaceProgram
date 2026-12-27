package io.github.jxt159753.blockspaceprogram.assembly;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Collapse each stage's inert mass and tanks into one propulsion node for a VAB vacuum budget. */
public record ReferenceRocket(List<Stage> stages) {
    public record Stage(String engine, Map<String, Integer> blocks) {}

    private static JsonObject data(String path) throws IOException {
        Path file = Path.of(System.getProperty("blockspaceprogram.projectDirectory"),
                "src/main/resources/data/blockspaceprogram", path + ".json");
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    public List<StagePerformance> performance() throws IOException {
        var properties = data("data_maps/block/part_properties").getAsJsonObject("values");
        var nodes = new ArrayList<ShipDesign.Node>();
        var links = new ArrayList<ShipDesign.Link>();
        // Input order is liftoff first. The root node must be the last stage.
        for (int i = stages.size() - 1; i >= 0; i--) {
            var stage = stages.get(i);
            var drives = new ArrayList<PartEngine>();
            double dry;
            if (stage.engine().equals("combustion_chamber")) {
                var engine = data("data_maps/block/engine_performance").getAsJsonObject("values")
                        .getAsJsonObject("blockspaceprogram:combustion_chamber");
                var nozzle = engine.getAsJsonArray("tiers").get(0).getAsJsonObject();
                if (nozzle.get("segments").getAsInt() != 1 || stage.blocks().getOrDefault("nozzle_segment", 0) != 1) {
                    throw new IllegalArgumentException("Expected one nozzle segment");
                }
                var rating = new EnginePerformance(engine.get("thrust").getAsDouble(),
                        nozzle.get("vacuum_specific_impulse").getAsDouble(), nozzle.get("sea_level_specific_impulse").getAsDouble());
                drives.add(new PartEngine(new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN), rating, 0));
                dry = properties.getAsJsonObject("blockspaceprogram:combustion_chamber").get("mass").getAsDouble();
            } else {
                var engine = data("part_template/" + stage.engine());
                for (var part : engine.getAsJsonArray("engines")) {
                    drives.add(PartEngine.CODEC.parse(JsonOps.INSTANCE, part).getOrThrow());
                }
                dry = engine.getAsJsonObject("properties").get("mass").getAsDouble();
            }
            double fuel = 0;
            for (var component : stage.blocks().entrySet()) {
                String id = component.getKey().contains(":") ? component.getKey() : "blockspaceprogram:" + component.getKey();
                var block = properties.getAsJsonObject(id);
                if (block == null && id.equals("minecraft:iron_bars")) block = new JsonObject();
                if (block == null) throw new IllegalArgumentException("No mass for " + id);
                dry += component.getValue() * (block.has("mass") ? block.get("mass").getAsDouble() : 1);
                if (block.has("fuel_capacity")) {
                    fuel += component.getValue() * block.getAsJsonObject("fuel_capacity").get("blockspaceprogram:fuel")
                            .getAsDouble();
                }
            }
            var stats = new BlockPartProperties(dry, Map.of(ResourceLocation.parse("blockspaceprogram:fuel"), fuel),
                    0, 0, 0, 0, 0, 0, 0, 0);
            var sample = PartFixtures.box(new BlockPos(1, 1, 1));
            var part = new Part(sample.size(), stats, sample.centerOfMass(), sample.inertia(),
                    Set.of(PartType.ENGINE, PartType.FUEL_TANK), List.of(), drives, Optional.empty(), Optional.empty(),
                    List.of(), List.of(), List.of());
            if (!nodes.isEmpty()) links.add(ShipStagingFixture.link(nodes.size() - 1, nodes.size(), i + 1));
            nodes.add(ShipDesign.Node.placed(part, PartPose.ROOT).withStages(i, -1));
        }
        return StagePerformance.calculate(new ShipDesign(nodes, links, stages.size()));
    }
}
