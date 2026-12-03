package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.PayloadExtent;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.NbtOps;
import org.junit.Test;

public class RevolvedShellTest {
    @Test
    public void fairingKeepsItsStyleAndTessellatesAfterDecoding() {
        var payload = List.of(new PayloadExtent(4, 7, -1.5, -1.5, 1.5, 1.5));
        for (var style : Style.values()) {
            double lengthRatio = style.silhouette().lengthRatio() * 1.25;
            double drag = style.silhouette().dragCoefficient() * 0.9;
            var profile = RevolvedProfile.fairing(1.5, payload, lengthRatio).profile();
            var material = Kind.FAIRING.defaults();
            var shell = RevolvedShell.fairing(profile, material, style, drag);
            var saved = RevolvedShell.CODEC.encodeStart(NbtOps.INSTANCE, shell).getOrThrow();
            var loaded = RevolvedShell.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(shell, loaded);
            assertEquals(Optional.of(style), loaded.fairingStyle());
            assertEquals(drag, loaded.dragCoefficient(), 0);
            assertTrue(profile.rings().size() <= RevolvedProfile.MAX_RINGS);
            assertTrue(loaded.geometry().rings().size() > RevolvedProfile.MAX_RINGS);
            assertEquals(shell.mesh(), loaded.mesh());
            assertEquals(shell.mass(), shell.massSamples().stream().mapToDouble(RevolvedProfile.Sample::weight).sum()
                    * material.surfaceDensity(), 1e-9);
            var shoulder = profile.rings().get(profile.rings().size() - 2);
            assertEquals(2 * profile.radius() * lengthRatio, profile.rings().getLast().y() - shoulder.y(), 1e-9);
        }
    }

    @Test
    public void legacyFairingUsesOgiveAtItsSavedHeightAndKeepsItsStraightFlare() {
        var encoded = JsonParser.parseString("""
                {
                  "kind": "fairing",
                  "profile": [
                    {"height": 0, "radius": 2},
                    {"height": 1, "radius": 3},
                    {"height": 4, "radius": 3},
                    {"height": 8.5, "radius": 0}
                  ],
                  "mass": 85,
                  "drag_coefficient": 1.1
                }
                """);
        var loaded = RevolvedShell.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        var ogive = NoseConeProfile.OGIVE.tessellate(NoseConeProfile.control(6, 0.75));
        var geometry = loaded.geometry();
        assertEquals(new Ring(0, 2), geometry.rings().getFirst());
        assertEquals(new Ring(1, 3), geometry.rings().get(1));
        assertEquals(new Ring(8.5, 0), geometry.rings().getLast());
        assertEquals(ogive.rings().get(1).radius(), geometry.rings().get(3).radius(), 1e-9);
        assertEquals(85, loaded.mass(), 0);
        assertEquals(1.1, loaded.dragCoefficient(), 0);
    }
}
