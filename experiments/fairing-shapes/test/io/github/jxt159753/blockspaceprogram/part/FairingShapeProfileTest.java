package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class FairingShapeProfileTest {
    private static final double EPSILON = 1e-9;

    @Test
    public void usesHalfTheWidthOnlyForACompleteCenteredDeck() {
        var solid = layer(3, 0, false);
        assertEquals(1.5, FairingShapeProfile.deckRadius(new ArrayList<>(solid), 0.5, 0.5), EPSILON);
        assertEquals(Math.hypot(2, 1.5), FairingShapeProfile.deckRadius(new ArrayList<>(solid), 1, 0.5), EPSILON);
        solid.remove(new Cell(0, 0, 0));
        assertEquals(Math.hypot(1.5, 1.5), FairingShapeProfile.deckRadius(new ArrayList<>(solid), 0.5, 0.5), EPSILON);
    }

    @Test
    public void keepsTheCylinderForSmallCargo() {
        var fit = FairingShapeProfile.fit(-1, 1.5, requiredRadius(0.5), 3, NoseConeProfile.OGIVE, 1.5, 0.3);
        assertEquals(0, fit.rise(), EPSILON);
        assertEquals(0, fit.floor(), EPSILON);
        assertEquals(1.5, fit.profile().radiusAt(0), EPSILON);
        assertEquals(1.5, fit.profile().radiusAt(fit.shoulder()), EPSILON);
    }

    @Test
    public void leavesClearanceInTheFacetsAndKeepsTheFlareWithinTwentyDegrees() {
        double cargo = 1.5;
        var fit = FairingShapeProfile.fit(-1, 1.5, requiredRadius(cargo), 3, NoseConeProfile.CONE, 1, 0.4);
        assertTrue(fit.floor() >= fit.rise() + FairingShapeProfile.CLEARANCE);
        assertEquals(20, Math.toDegrees(Math.atan(1.5 * (fit.radius() - fit.base()) / fit.rise())), EPSILON);
        double halfSector = Math.PI / RevolvedProfile.SECTORS;
        for (int i = 0; i < RevolvedProfile.SECTORS; i++) {
            double angle = (2 * i + 1) * halfSector;
            double corner = cargo * (Math.abs(Math.cos(angle)) + Math.abs(Math.sin(angle)));
            assertTrue(fit.radius() * Math.cos(halfSector) - corner >= FairingShapeProfile.CLEARANCE - EPSILON);
        }
        var profile = fit.profile();
        assertEquals(fit.radius(), profile.radiusAt(fit.floor()), EPSILON);
        assertEquals(2 * fit.radius(), profile.rings().getLast().y() - fit.shoulder(), EPSILON);
        for (int i = 1; i < profile.rings().size(); i++) {
            var a = profile.rings().get(i - 1);
            var b = profile.rings().get(i);
            if (a.y() >= 0 && b.y() <= fit.rise()) {
                double angle = Math.toDegrees(Math.atan2(b.radius() - a.radius(), b.y() - a.y()));
                assertTrue(angle <= 20);
            }
        }
    }

    @Test
    public void tapersWithinTheWidePanelLayerAndRejectsBrokenOutlines() {
        var outline = layer(5, 0, true);
        outline.addAll(layer(5, 1, false));
        outline.addAll(layer(3, 2, true));
        var profile = FairingShapeProfile.panelColumns(outline).getFirst().profile();
        assertEquals(2.5, profile.radiusAt(1), EPSILON);
        assertEquals(2.0, profile.radiusAt(1.5), EPSILON);
        assertEquals(1.5, profile.radiusAt(2), EPSILON);
        outline.remove(new Cell(2, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> FairingShapeProfile.panelColumns(outline));
    }

    private static double requiredRadius(double halfWidth) {
        return FairingShapeProfile.payloadRadius((x, z) -> halfWidth * (Math.abs(x) + Math.abs(z)));
    }

    private static Set<Cell> layer(int width, int y, boolean hollow) {
        int half = width / 2;
        var cells = new HashSet<Cell>();
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                if (!hollow || Math.abs(x) == half || Math.abs(z) == half) {
                    cells.add(new Cell(x, y, z));
                }
            }
        }
        return cells;
    }
}
