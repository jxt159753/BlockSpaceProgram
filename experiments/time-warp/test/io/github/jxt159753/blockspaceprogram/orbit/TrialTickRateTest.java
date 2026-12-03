package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class TrialTickRateTest {
    @Test
    public void retainsAnExistingVanillaRateAcrossGears() {
        var first = TrialTickRate.apply(null, 27.5F, 2);
        var last = TrialTickRate.apply(first, first.applied(), 4);
        assertEquals(80, last.applied(), 0);
        assertEquals(27.5, last.restore(80), 0);
    }

    @Test
    public void preservesAnInterveningVanillaCommandAndUsesItAsTheNextBaseline() {
        var first = TrialTickRate.apply(null, 20, 2);
        assertFalse(first.owns(32));
        assertEquals(32, first.restore(32), 0);
        var next = TrialTickRate.apply(first, 32, 3);
        assertEquals(32, next.restore(60), 0);
    }
}
