package io.github.jxt159753.blockspaceprogram.assembly;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.RotationDirection;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ShipWrenchSettingsTest {
    @Test
    public void roundTripsPaintSettings() {
        var settings = new ShipWrenchSettings(Mode.PAINT, Scope.LAYER, DyeColor.RED, RotationDirection.UP);
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

        assertEquals("paint", data.getAsJsonObject().get("mode").getAsString());
        assertEquals("layer", data.getAsJsonObject().get("scope").getAsString());
        assertEquals("red", data.getAsJsonObject().get("color").getAsString());
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
    }

    @Test
    public void roundTripsRelativeDirection() {
        var settings = new ShipWrenchSettings(Mode.ROTATE, Scope.LAYER, DyeColor.WHITE, RotationDirection.LEFT);
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

        assertEquals("left", data.getAsJsonObject().get("direction").getAsString());
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
        assertEquals(settings, ShipWrenchSettings.fromIds(5, 1, 0, 4));
    }

    @Test
    public void roundTripsExtrudeModeWithoutUsingItsSavedScope() {
        var settings = new ShipWrenchSettings(Mode.EXTRUDE, Scope.GROUP, DyeColor.WHITE, RotationDirection.UP);
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

        assertEquals("extrude", data.getAsJsonObject().get("mode").getAsString());
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
        assertEquals(settings, ShipWrenchSettings.fromIds(6, 2, 0, 0));
        assertFalse(Mode.EXTRUDE.usesScope());
    }

    @Test
    public void roundTripsShipHandlingModesWithoutUsingTheirSavedScope() {
        for (var mode : new Mode[]{Mode.CARRY, Mode.DELETE}) {
            var settings = new ShipWrenchSettings(mode, Scope.GROUP, DyeColor.WHITE, RotationDirection.UP);
            var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

            assertEquals(mode == Mode.CARRY ? "carry" : "delete", data.getAsJsonObject().get("mode").getAsString());
            assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
            assertEquals(settings, ShipWrenchSettings.fromIds(mode == Mode.CARRY ? 7 : 8, 2, 0, 0));
            assertFalse(mode.usesScope());
        }
    }

    @Test
    public void roundTripsRefuelWithTheNextModeId() {
        var settings = new ShipWrenchSettings(Mode.REFUEL, Scope.SINGLE, DyeColor.WHITE, RotationDirection.UP);
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

        assertEquals("refuel", data.getAsJsonObject().get("mode").getAsString());
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
        assertEquals(settings, ShipWrenchSettings.fromIds(9, 0, 0, 0));
        assertFalse(Mode.REFUEL.usesScope());
        assertTrue(Mode.REFUEL.targetsCollisionCells());
    }

    @Test
    public void defaultsMissingOrUnreadableDirection() {
        var data = JsonParser.parseString("""
                {"mode":"paint","scope":"layer","color":"red"}
                """).getAsJsonObject();
        var expected = new ShipWrenchSettings(Mode.PAINT, Scope.LAYER, DyeColor.RED, RotationDirection.UP);

        assertEquals(expected, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
        data.addProperty("direction", "sideways");
        assertEquals(expected, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
    }

    @Test
    public void resolvesDirectionsAgainstCurrentHorizontalFacing() {
        assertEquals(Direction.EAST, RotationDirection.FRONT.resolve(Direction.EAST));
        assertEquals(Direction.NORTH, RotationDirection.FRONT.resolve(Direction.NORTH));
        assertEquals(Direction.WEST, RotationDirection.BACK.resolve(Direction.EAST));
        assertEquals(Direction.NORTH, RotationDirection.LEFT.resolve(Direction.EAST));
        assertEquals(Direction.SOUTH, RotationDirection.RIGHT.resolve(Direction.EAST));
        assertEquals(Direction.UP, RotationDirection.UP.resolve(Direction.WEST));
        assertEquals(Direction.DOWN, RotationDirection.DOWN.resolve(Direction.SOUTH));
    }

    @Test
    public void functionModeUsesScopeAndKeepsExistingNetworkIds() {
        var settings = new ShipWrenchSettings(Mode.FUNCTION, Scope.GROUP, DyeColor.WHITE, RotationDirection.UP);
        assertTrue(Mode.FUNCTION.editsHull());
        assertTrue(Mode.FUNCTION.usesScope());
        assertEquals(settings, ShipWrenchSettings.fromIds(10, 2, 0, 0));
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
    }

    @Test
    public void rejectsInvalidNetworkIds() {
        assertEquals(ShipWrenchSettings.DEFAULT, ShipWrenchSettings.fromIds(0, 0, 0, 0));
        assertEquals(new ShipWrenchSettings(Mode.PAINT, Scope.GROUP, DyeColor.BLACK, RotationDirection.UP),
                ShipWrenchSettings.fromIds(4, 2, 15, 0));
        assertNull(ShipWrenchSettings.fromIds(-1, 0, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(11, 0, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(0, -1, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 3, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 0, -1, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 0, 16, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 0, 0, -1));
        assertNull(ShipWrenchSettings.fromIds(0, 0, 0, 6));
    }
}
