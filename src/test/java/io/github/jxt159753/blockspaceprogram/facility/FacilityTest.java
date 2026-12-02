package io.github.jxt159753.blockspaceprogram.facility;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FacilityTest {
    @Test
    public void roundsMassUsageToWholeKilograms() {
        var facility = Facility.LAUNCH_PAD;
        assertEquals(1615L, amount(facility.usage(1615.4060801052008, false)));
        assertEquals(1616L, amount(facility.usage(1615.6, false)));
    }

    @Test
    public void roundsAnExceededMassUpAndShowsTheExactLimit() {
        var facility = Facility.LAUNCH_PAD;
        var limit = new FacilityLimit(1, 100);
        assertNull(facility.rejection(limit, 100));
        var rejection = (TranslatableContents) facility.rejection(limit, 100.01).getContents();
        assertEquals(101L, amount((Component) rejection.getArgs()[2]));
        assertEquals(100L, amount((Component) rejection.getArgs()[3]));
        assertEquals(101L, amount(facility.usage(100.01, true)));

        var fractionalLimit = new FacilityLimit(1, 100.75);
        var fractionalRejection = (TranslatableContents) facility.rejection(fractionalLimit, 100.76).getContents();
        assertEquals(101L, amount((Component) fractionalRejection.getArgs()[2]));
        assertEquals(100.75, amount((Component) fractionalRejection.getArgs()[3]));
    }

    private static Object amount(Component quantity) {
        return ((TranslatableContents) quantity.getContents()).getArgs()[0];
    }
}
