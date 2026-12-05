package io.github.jxt159753.blockspaceprogram.orbit;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ApsisTimesTest {
    private static final double MU = 1e12;

    @Test
    public void ellipticalCountdownReachesApoapsisAndWrapsAtPeriapsis() {
        double period = 1800;
        double axis = Math.cbrt(MU * Math.pow(period / Math.TAU, 2));
        var ellipse = OrbitElements.fromSemiMajorAxis(axis, 0.3, 0, 0, 0, 0, 1_000_000);
        double apoapsis = ellipse.epochSeconds() + period / 2;
        var nearlyThere = ApsisTimes.from(ellipse, MU, apoapsis - 0.25);
        assertEquals(0.25, nearlyThere.apoapsis(), 1e-8);
        assertEquals(period / 2 + 0.25, nearlyThere.periapsis(), 1e-8);
        assertEquals(ellipse.apoapsis(), ellipse.stateAt(MU, apoapsis).position().length(), 1e-8);
        var pastPeriapsis = ApsisTimes.from(ellipse, MU, ellipse.epochSeconds() + period + 1);
        assertEquals(period - 1, pastPeriapsis.periapsis(), 1e-8);
    }

    @Test
    public void openConicsOnlyHaveAnUpcomingPeriapsisWhileInbound() {
        double axis = 90000;
        var hyperbola = OrbitElements.fromSemiMajorAxis(-axis, 1.5, 0, 0, 0, -1, 100);
        double transit = Math.sqrt(axis * axis * axis / MU);
        var inbound = ApsisTimes.from(hyperbola, MU, 100);
        assertEquals(transit, inbound.periapsis(), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, inbound.apoapsis(), 0);
        assertEquals(Double.POSITIVE_INFINITY, ApsisTimes.from(hyperbola, MU, 101 + transit).periapsis(), 0);

        var parabola = new OrbitElements(axis, 1, 0, 0, 0, -1, 100);
        assertEquals(transit / 2, ApsisTimes.from(parabola, MU, 100).periapsis(), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, ApsisTimes.from(parabola, MU, 101 + transit / 2).periapsis(), 0);
    }
}
