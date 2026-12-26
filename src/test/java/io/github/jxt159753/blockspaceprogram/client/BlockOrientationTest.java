package io.github.jxt159753.blockspaceprogram.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class BlockOrientationTest {
    @Test
    public void contactFaceFollowsEveryPlacementAndWrenchRotation() throws IOException {
        for (var name : List.of("separation_interface", "docking_interface", "fairing_base")) {
            assertEquals("blockspaceprogram:block/connector", asset("models/block/" + name).get("parent").getAsString());
            var variants = asset("blockstates/" + name).getAsJsonObject("variants");
            for (var direction : Direction.values()) {
                String prefix = name.equals("docking_interface") ? "mode=port," : "";
                var variant = variants.getAsJsonObject(prefix + "facing=" + direction.getName());
                assertEquals(name, "blockspaceprogram:block/" + name, variant.get("model").getAsString());
                assertFalse(name, GsonHelper.getAsBoolean(variant, "uvlock", false));
                assertEquals(name, direction, rotated(variant, Direction.NORTH));
            }
        }
    }

    @Test
    public void stripeTouchesOnlyTheFrontEdgeOfAllFourSideFaces() throws IOException {
        var faces = asset("models/block/connector").getAsJsonArray("elements").get(0)
                .getAsJsonObject().getAsJsonObject("faces");
        assertEquals("#front", faces.getAsJsonObject("north").get("texture").getAsString());
        assertEquals("#back", faces.getAsJsonObject("south").get("texture").getAsString());
        for (var side : List.of(Direction.UP, Direction.DOWN, Direction.WEST, Direction.EAST)) {
            var face = faces.getAsJsonObject(side.getName());
            assertEquals("#side", face.get("texture").getAsString());
            var uv = new BlockFaceUV(new float[]{0, 0, 16, 16}, GsonHelper.getAsInt(face, "rotation", 0));
            for (int i = 0; i < 4; i++) {
                var vertex = FaceInfo.fromFacing(side).getVertexInfo(i);
                assertEquals(side.getName(), vertex.zFace == FaceInfo.Constants.MIN_Z, uv.getV(i) == 0);
            }
        }
    }

    @Test
    public void foldedWingHingeAndCellFacesMatchDeploymentAndLightAxes() throws IOException {
        var variants = asset("blockstates/solar_panel").getAsJsonObject("variants");
        for (var direction : Direction.values()) {
            for (var axis : Direction.Axis.values()) {
                if (direction.getAxis() == axis) continue;
                String key = "axis=" + axis.getName() + ",facing=" + direction.getName();
                var variant = variants.getAsJsonObject(key);
                var model = variant.get("model").getAsString();
                var normal = model.endsWith("_side") ? Direction.EAST : Direction.UP;
                assertEquals(key, direction, rotated(variant, Direction.NORTH));
                assertEquals(key, axis, rotated(variant, normal).getAxis());
            }
        }
    }

    @Test
    public void chamberOutletNozzleAndRcsMountFollowTheirBlockStates() throws IOException {
        var chambers = asset("blockstates/combustion_chamber").getAsJsonObject("variants");
        var quads = asset("blockstates/rcs_quad").getAsJsonObject("variants");
        for (var direction : Direction.values()) {
            String key = "facing=" + direction.getName();
            assertEquals(key, direction, rotated(chambers.getAsJsonObject(key), Direction.DOWN));
            assertEquals(key, direction, rotated(quads.getAsJsonObject(key), Direction.UP));
        }
        for (var element : asset("blockstates/nozzle_segment").getAsJsonArray("multipart")) {
            var piece = element.getAsJsonObject();
            var facing = piece.getAsJsonObject("when").get("facing").getAsString();
            assertEquals(facing, rotated(piece.getAsJsonObject("apply"), Direction.DOWN).getName());
        }
    }

    private static Direction rotated(JsonObject variant, Direction local) {
        var rotation = BlockModelRotation.by(GsonHelper.getAsInt(variant, "x", 0), GsonHelper.getAsInt(variant, "y", 0));
        // Use the same matrix as FaceBakery and BlockModel, including combined X/Y rotations.
        return Direction.rotate(rotation.getRotation().getMatrix(), local);
    }

    private static JsonObject asset(String path) throws IOException {
        try (var stream = BlockOrientationTest.class.getResourceAsStream("/assets/blockspaceprogram/" + path + ".json");
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
