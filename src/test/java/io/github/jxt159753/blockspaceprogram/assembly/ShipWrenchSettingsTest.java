package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings.Mode;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import net.minecraft.world.item.DyeColor;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ShipWrenchSettingsTest {
    @Test
    public void roundTripsPaintSettings() {
        var settings = new ShipWrenchSettings(Mode.PAINT, Scope.LAYER, DyeColor.RED);
        var data = ShipWrenchSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();

        assertEquals("paint", data.getAsJsonObject().get("mode").getAsString());
        assertEquals("layer", data.getAsJsonObject().get("scope").getAsString());
        assertEquals("red", data.getAsJsonObject().get("color").getAsString());
        assertEquals(settings, ShipWrenchSettings.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
    }

    @Test
    public void rejectsInvalidNetworkIds() {
        assertEquals(ShipWrenchSettings.DEFAULT, ShipWrenchSettings.fromIds(0, 0, 0));
        assertEquals(new ShipWrenchSettings(Mode.PAINT, Scope.GROUP, DyeColor.BLACK), ShipWrenchSettings.fromIds(4, 2, 15));
        assertNull(ShipWrenchSettings.fromIds(-1, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(5, 0, 0));
        assertNull(ShipWrenchSettings.fromIds(0, -1, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 3, 0));
        assertNull(ShipWrenchSettings.fromIds(0, 0, -1));
        assertNull(ShipWrenchSettings.fromIds(0, 0, 16));
    }
}
