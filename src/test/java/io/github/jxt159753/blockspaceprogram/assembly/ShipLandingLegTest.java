package io.github.jxt159753.blockspaceprogram.assembly;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ShipLandingLegTest {
    private static final Path DATA = Path.of(System.getProperty("blockspaceprogram.projectDirectory"),
            "src/main/resources/data/blockspaceprogram");
    private static final String STANDARD = "blockspaceprogram:landing_leg";
    private static final String HEAVY = "blockspaceprogram:heavy_landing_leg";

    @BeforeClass
    public static void bootstrap() {
        HullRegionTest.bootstrap();
    }

    @Test
    public void mixedHullKeepsEachMountAndItsOwnDeploymentTime() throws IOException {
        // Use distinct palette entries to check both sides of the hinge-to-block conversion.
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                BlockPos.ZERO.west(), Blocks.COPPER_BLOCK.defaultBlockState()), BlockPos.ZERO);
        var saved = HullRegion.CODEC.encodeStart(JsonOps.INSTANCE, hull).getOrThrow().getAsJsonObject();
        var profiles = read("data_maps/block/landing_leg_performance").getAsJsonObject("values");
        var legs = JsonParser.parseString("""
                [
                  {"foot":[0.5,0.5,0.5],"direction":"down","down":"down"},
                  {"foot":[-1,1,0.5],"direction":"west","down":"down"}
                ]
                """).getAsJsonArray();
        legs.get(0).getAsJsonObject().add("performance", profiles.get(STANDARD));
        legs.get(1).getAsJsonObject().add("performance", profiles.get(HEAVY));
        saved.getAsJsonObject("summary").add("landing_legs", legs);
        var restored = HullRegion.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        var design = new ShipDesign(List.of(ShipDesign.Node.hull(restored, new BlockPos(4, 2, 0))), List.of(), 1);
        var mounts = ShipLandingLeg.mounts(design);
        var standard = mounts.get(0);
        var heavy = mounts.get(1);
        assertSame(Blocks.IRON_BLOCK.defaultBlockState(), standard.mountState(design));
        assertSame(Blocks.COPPER_BLOCK.defaultBlockState(), heavy.mountState(design));

        var state = new ShipLandingLegs(design, ShipLandingLegs.nodes(design));
        assertEquals(0, heavy.deployment(state.progress(heavy)).stroke(), 0);
        state.request(true, new BitSet());
        assertEquals(1, state.advance(standard, 1.5), 0);
        assertEquals(0.75, state.advance(heavy, 1.5), 0);
        assertEquals(ShipFlightControl.LandingLegStatus.MOVING, state.status(new BitSet()));
        assertEquals(1, state.advance(heavy, 0.5), 0);
        assertEquals(ShipFlightControl.LandingLegStatus.DEPLOYED, state.status(new BitSet()));
        var deployed = heavy.deployment(1);
        assertEquals(3, deployed.stroke(), 0);
        assertEquals(5, deployed.length(), 0);
        assertEquals(-2.5, deployed.foot(new Vector3d()).x, 1.0e-8);

        var velocity = new Vector3d(0, -10, 0);
        var normal = new Vector3d(0, 1, 0);
        assertEquals(2, LandingSuspension.touchdownExcess(velocity, normal, standard.maxTouchdownSpeed()), 0);
        assertEquals(0, LandingSuspension.touchdownExcess(velocity, normal, heavy.maxTouchdownSpeed()), 0);
        assertEquals(12, heavy.maxTouchdownSpeed(), 0);
        assertEquals(1, LandingSuspension.touchdownExcess(new Vector3d(0, -13, 0), normal, heavy.maxTouchdownSpeed()), 0);

        state.request(false, new BitSet());
        assertEquals(0, state.advance(standard, 1.5), 0);
        assertEquals(0.25, state.advance(heavy, 1.5), 0);
        assertEquals(ShipFlightControl.LandingLegStatus.MOVING, state.status(new BitSet()));
        assertEquals(0, state.advance(heavy, 0.5), 0);
        assertEquals(ShipFlightControl.LandingLegStatus.RETRACTED, state.status(new BitSet()));
    }

    @Test
    public void bothLegsAreTaggedAndTheLongerLegCostsMoreMass() throws IOException {
        JsonArray tagged = read("tags/block/landing_legs").getAsJsonArray("values");
        var properties = read("data_maps/block/part_properties").getAsJsonObject("values");
        for (String id : List.of(STANDARD, HEAVY)) {
            assertTrue(tagged.asList().stream().anyMatch(entry -> id.equals(entry.getAsString())));
        }
        assertEquals(40, properties.getAsJsonObject(STANDARD).get("mass").getAsDouble(), 0);
        assertEquals(80, properties.getAsJsonObject(HEAVY).get("mass").getAsDouble(), 0);
    }

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(DATA.resolve(path + ".json"))).getAsJsonObject();
    }
}
