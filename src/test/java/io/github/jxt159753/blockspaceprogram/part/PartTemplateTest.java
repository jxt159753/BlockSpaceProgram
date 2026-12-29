package io.github.jxt159753.blockspaceprogram.part;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PartTemplateTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void listsEveryBundledPartTemplateExactlyOnce() throws IOException, URISyntaxException {
        var resource = PartTemplate.class.getResource("/data/blockspaceprogram/part_template");
        assertNotNull("Missing bundled part template directory", resource);
        var directory = Path.of(resource.toURI());
        Set<String> bundledFiles;
        try (var paths = Files.walk(directory)) {
            bundledFiles = paths.filter(Files::isRegularFile)
                    .map(directory::relativize)
                    .map(path -> path.toString().replace(File.separatorChar, '/'))
                    .filter(path -> path.endsWith(".json"))
                    .collect(Collectors.toCollection(TreeSet::new));
        }

        var listedFiles = new TreeSet<String>();
        for (String id : PartTemplate.BUILT_IN_IDS) {
            assertTrue("Duplicate built-in part template ID " + id, listedFiles.add(id + ".json"));
        }
        var unlistedFiles = new TreeSet<>(bundledFiles);
        unlistedFiles.removeAll(listedFiles);
        assertTrue("Part template files missing from the built-in list: " + unlistedFiles, unlistedFiles.isEmpty());
        listedFiles.removeAll(bundledFiles);
        assertTrue("Built-in part templates without JSON files: " + listedFiles, listedFiles.isEmpty());
    }

    @Test
    public void snapshotsMultipleEnginesAndDisplayFieldsOnDiskAndWire() {
        var part = decode("""
                {
                  "name": {"translate": "test.engine", "fallback": "Twin Engine"},
                  "size": [3, 2, 3],
                  "connectors": [{"kind": "stack", "center": [1.5, 2, 1.5], "normal": "up", "width": 3, "height": 3}],
                  "engines": [
                    {"outlet": {"position": [0.5, 0, 1.5], "face": "down"},
                     "performance": {"thrust": 6000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235}},
                    {"outlet": {"position": [2.5, 0, 1.5], "face": "down"},
                     "performance": {"thrust": 6000, "vacuum_specific_impulse": 350, "sea_level_specific_impulse": 235,
                                     "gimbal_degrees": 4.5},
                     "electric_power": 500, "exit_area": 2.25}
                  ],
                  "properties": {"mass": 220, "electric_capacity": 4000},
                  "display_model": "test:part/twin_engine"
                }
                """).createPart().getOrThrow();
        assertEquals(new BlockPos(3, 2, 3), part.size());
        assertEquals(new Vec3(3, 2, 3), part.modelSize());
        assertEquals(12, part.connectors().getFirst().sizeQuarters());
        assertEquals(2, part.engines().size());
        assertEquals(1, part.engines().getFirst().exitArea(), 0);
        assertEquals(2.25, part.engines().getLast().exitArea(), 0);
        assertEquals(0, part.engines().getFirst().performance().gimbalDegrees(), 0);
        assertEquals(4.5, part.engines().getLast().performance().gimbalDegrees(), 0);
        assertEquals(12_000, part.properties().thrust(), 0);
        assertEquals(500, part.properties().electricPower(), 0);
        assertEquals(4_000, part.properties().electricCapacity(), 0);
        assertEquals(ResourceLocation.parse("test:part/twin_engine"), part.displayModel().orElseThrow());

        var nbt = Part.CODEC.encodeStart(NbtOps.INSTANCE, part).getOrThrow();
        assertEquals(part, Part.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            Part.STREAM_CODEC.encode(buffer, part);
            buffer.writeInt(123);
            var synced = Part.STREAM_CODEC.decode(buffer);
            assertEquals(part.size(), synced.size());
            assertEquals(part.connectors(), synced.connectors());
            assertEquals(part.engines(), synced.engines());
            assertEquals(part.displayModel(), synced.displayModel());
            assertEquals(part.name(), synced.name());
            assertEquals(123, buffer.readInt());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void builtinGimbalLimitsAreBakedPerNozzle() throws IOException {
        var limits = Map.of("small_engine", 6, "landing_thruster", 10, "sea_level_engine", 5, "medium_engine", 5,
                "vacuum_engine", 3, "large_engine", 4, "ion_engine", 0);
        for (var entry : limits.entrySet()) {
            var part = PartFixtures.template(entry.getKey());
            assertEquals(entry.getKey().equals("large_engine") ? 4 : 1, part.engines().size());
            for (var engine : part.engines()) {
                assertEquals(entry.getValue(), engine.performance().gimbalDegrees(), 0);
            }
        }
    }

    @Test
    public void landingThrusterHasOneSideMountAndOneChemicalOutlet() throws IOException {
        var part = PartFixtures.template("landing_thruster");
        assertEquals(new BlockPos(1, 1, 1), part.size());
        assertEquals(8, part.properties().mass(), 0);
        assertEquals(List.of(new PartConnector(PartConnector.Kind.SURFACE, new Vec3(0.5, 0.5, 0),
                Direction.NORTH, 1, 1)), part.connectors());
        var engine = part.engines().getFirst();
        assertEquals(new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN), engine.outlet());
        assertEquals(new EnginePerformance(3_000, 340, 240, 10), engine.performance());
        assertEquals(Math.PI * 0.25 * 0.25, engine.exitArea(), 1e-12);
        assertEquals(0, engine.electricPower(), 0);
        assertEquals(ResourceLocation.parse("blockspaceprogram:part/landing_thruster"), part.displayModel().orElseThrow());
    }

    @Test
    public void defaultsAnOmittedExitArea() {
        var part = decode("""
                {
                  "name": "Old Engine", "size": [1, 1, 1], "connectors": [],
                  "engines": [{
                    "outlet": {"position": [0.5, 0, 0.5], "face": "down"},
                    "performance": {"thrust": 6000, "vacuum_specific_impulse": 260, "sea_level_specific_impulse": 235}
                  }],
                  "properties": {"mass": 50}
                }
                """).createPart().getOrThrow();
        var nbt = Part.CODEC.encodeStart(NbtOps.INSTANCE, part).getOrThrow();
        assertFalse(nbt.toString().contains("exit_area"));
        assertEquals(1, Part.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow().engines().getFirst().exitArea(), 0);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            Part.STREAM_CODEC.encode(buffer, part);
            buffer.writeInt(123);
            assertEquals(1, Part.STREAM_CODEC.decode(buffer).engines().getFirst().exitArea(), 0);
            assertEquals(123, buffer.readInt());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void nameIdentifiesTemplateWithoutDisplayModelAndSizesAreBounded() {
        String template = """
                {"name": "Panel", "size": [%d, 1, 1], "connectors": [], "engines": [], "properties": {}}
                """;
        var part = decode(template.formatted(Part.MAX_SIDE)).createPart().getOrThrow();
        assertEquals("Panel", part.name().orElseThrow().getString());
        assertTrue(part.displayModel().isEmpty());
        assertTrue(part.rcs().isEmpty());
        assertEquals(0, part.properties().wheelTorque(), 0);
        assertEquals(new BlockPos(Part.MAX_SIDE, 1, 1), part.size());
        assertFalse(decode(template.formatted(Part.MAX_SIDE + 1)).createPart().isSuccess());
    }

    @Test
    public void storesTemplateRcsAndWheelTorque() {
        var template = decode("""
                {
                  "name": "RCS pair", "size": [2, 1, 1], "connectors": [], "engines": [],
                  "properties": {"wheel_torque": 23},
                  "rcs": [
                    {"outlet": {"position": [1, 0.5, 0.5], "face": "east"},
                     "performance": {"thrust": 350, "isp": 220}},
                    {"outlet": {"position": [1, 0.5, 0.5], "face": "west"},
                     "performance": {"thrust": 350, "isp": 220}}
                  ]
                }
                """).createPart().getOrThrow();
        assertTrue(template.engines().isEmpty());
        assertEquals(2, template.rcs().size());
        assertEquals(23, template.properties().wheelTorque(), 0);
        var nbt = Part.CODEC.encodeStart(NbtOps.INSTANCE, template).getOrThrow();
        assertEquals(template, Part.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            Part.STREAM_CODEC.encode(buffer, template);
            buffer.writeInt(123);
            var synced = Part.STREAM_CODEC.decode(buffer);
            assertEquals(template.rcs(), synced.rcs());
            assertEquals(23, synced.properties().wheelTorque(), 0);
            assertEquals(123, buffer.readInt());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void snapshotsTemplateSolarPanelsOnDiskAndWire() {
        var part = decode("""
                {
                  "name": "Solar Wing", "size": [2, 1, 1], "connectors": [], "engines": [],
                  "properties": {"mass": 20},
                  "solar_panels": [
                    {"root": [2, 0.5, 0.5], "facing": "east", "axis": "y",
                     "performance": {"power": 240, "length": 4, "deploy_time": 2, "max_dynamic_pressure": 1800}}
                  ]
                }
                """).createPart().getOrThrow();
        var mount = new PartSolarPanel(new Vec3(2, 0.5, 0.5), Direction.EAST, Direction.Axis.Y,
                new PartSolarPanel.Performance(240, 4, 2, 1_800));
        assertEquals(List.of(mount), part.solarPanels());
        var nbt = Part.CODEC.encodeStart(NbtOps.INSTANCE, part).getOrThrow();
        assertEquals(part, Part.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            Part.STREAM_CODEC.encode(buffer, part);
            buffer.writeInt(123);
            assertEquals(List.of(mount), Part.STREAM_CODEC.decode(buffer).solarPanels());
            assertEquals(123, buffer.readInt());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void rejectsOldBlockGeometryAndScaleWithoutPartialParts() {
        var part = decode("""
                {"name": "Panel", "size": [2, 1, 2], "connectors": [], "engines": [], "properties": {}}
                """).createPart().getOrThrow();
        var saved = Part.CODEC.encodeStart(JsonOps.INSTANCE, part).getOrThrow().getAsJsonObject();
        assertTrue(saved.has("size"));
        assertFalse(saved.has("solar_panels"));
        assertFalse(saved.has("scale"));
        assertFalse(saved.has("blocks"));

        var oldTemplate = saved.deepCopy();
        oldTemplate.remove("size");
        oldTemplate.add("blocks", JsonParser.parseString("""
                [{"pos": [0, 0, 0], "state": {"Name": "minecraft:iron_block"}}]
                """));
        assertTrue(Part.CODEC.parse(JsonOps.INSTANCE, oldTemplate).resultOrPartial().isEmpty());
        oldTemplate.remove("name");
        assertTrue(Part.CODEC.parse(JsonOps.INSTANCE, oldTemplate).resultOrPartial().isEmpty());

        saved.addProperty("scale", 0.5);
        assertTrue(Part.CODEC.parse(JsonOps.INSTANCE, saved).resultOrPartial().isEmpty());
    }

    private static PartTemplate decode(String json) {
        return PartTemplate.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }
}
