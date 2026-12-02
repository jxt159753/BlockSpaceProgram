package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Appearance;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock.Style;
import java.util.Optional;
import net.minecraft.world.item.DyeColor;
import org.junit.Test;

public class NoseConeProfileTest {
    @Test
    public void matchesTheApprovedMassesAtTheThreeFixtureSizes() {
        var masses = new double[][] {
                {16.71, 150.41, 417.79},
                {9.23, 83.07, 230.75},
                {8.51, 76.56, 212.66},
                {8.91, 80.18, 222.72}
        };
        for (var style : NoseConeProfile.values()) {
            for (int size = 0; size < 3; size++) {
                var profile = style.tessellate(NoseConeProfile.control(1 + 2 * size, style.lengthRatio()));
                assertEquals(style.name(), masses[style.ordinal()][size], profile.area(false) * 5, 0.1);
            }
        }
    }

    @Test
    public void samplesEachStyleWithAClosedTipAndQuadraticAreaScaling() {
        for (var style : NoseConeProfile.values()) {
            var profile = style.tessellate(NoseConeProfile.control(1, style.lengthRatio()));
            var larger = style.tessellate(NoseConeProfile.control(5, style.lengthRatio()));
            assertEquals(1.0, 2 * profile.radius(), 0);
            assertEquals(style.lengthRatio(), profile.height(), 0);
            assertEquals(0, profile.rings().getLast().radius(), 0);
            assertEquals(16 * 48, profile.mesh(0, 2 * Math.PI, false).size());
            assertEquals(25 * profile.area(false), larger.area(false), 1e-10);
            for (int i = 1; i < profile.rings().size(); i++) {
                assertTrue(profile.rings().get(i).radius() <= profile.rings().get(i - 1).radius());
            }
        }
    }

    @Test
    public void serializesOnlyControlRingsAndKeepsPaintAndProperties() {
        var control = NoseConeProfile.control(3, 1.2);
        var nose = new RevolvedShell(ShellMaterial.Kind.NOSE_CONE, control, 36, 500, 0.23,
                Optional.of(new Appearance(Style.OGIVE, DyeColor.RED)));
        var data = RevolvedShell.CODEC.encodeStart(JsonOps.INSTANCE, nose).getOrThrow();
        assertEquals(2, data.getAsJsonObject().getAsJsonArray("profile").size());
        var loaded = RevolvedShell.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow();
        assertEquals(nose, loaded);
        assertEquals(3.6, loaded.geometry().height(), 1e-9);
        assertEquals(17, loaded.geometry().rings().size());
    }
}
