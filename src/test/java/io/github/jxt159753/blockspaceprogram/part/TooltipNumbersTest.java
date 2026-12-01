package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TooltipNumbersTest {
    @Test
    public void omitsInsignificantZerosAndGroupsThousands() {
        assertEquals("0", TooltipNumbers.format(0));
        assertEquals("1,600", TooltipNumbers.format(1_600));
        assertEquals("1,600.5", TooltipNumbers.format(1_600.5));
    }

    @Test
    public void roundsToTwoDecimalPlaces() {
        assertEquals("6.32", TooltipNumbers.format(6.324));
        assertEquals("6.33", TooltipNumbers.format(6.326));
        assertEquals("1,000", TooltipNumbers.format(999.999));
    }

    @Test
    public void convertsNewtonsWattsAndJoulesToKiloUnits() {
        assertEquals("40", TooltipNumbers.format(TooltipNumbers.toKilo(40_000)));
        assertEquals("0.35", TooltipNumbers.format(TooltipNumbers.toKilo(350)));
        assertEquals("1.5", TooltipNumbers.format(TooltipNumbers.toKilo(1_500)));
    }
}
