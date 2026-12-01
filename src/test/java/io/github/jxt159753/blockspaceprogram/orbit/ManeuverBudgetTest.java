package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion.Drive;
import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion.Group;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import java.util.List;
import org.junit.Test;

public class ManeuverBudgetTest {
    private static final Drive OFF = new Drive(0, 0, 0, 0);

    @Test
    public void estimatesTheSelectedBurnFromTheMassAfterEarlierNodesAndReportsShortfall() {
        var propulsion = new VacuumPropulsion(1_000, 100, 0, List.of(new Group(0, 100, new Drive(10_000, 0, 0, 2), OFF, 0)));
        var earlier = new Burn(10, new OrbitVector(120, 0, 0));
        var selected = new Burn(20, new OrbitVector(0, 0, -230));
        var expired = new Burn(1, new OrbitVector(2_000, 0, 0));
        var later = new Burn(30, new OrbitVector(500, 0, 0));
        var budget = ManeuverBudget.estimate(propulsion, List.of(expired, earlier, selected, later), selected, 2);
        double mass = 1_000 * Math.exp(-120 / 5_000.0);
        double consumed = mass * -Math.expm1(-230 / 5_000.0);
        double capacity = 5_000 * Math.log(1_000 / 900.0);
        assertTrue(budget.supplied());
        assertEquals(consumed / 2, budget.seconds(), 1e-9);
        assertEquals(capacity - 350, budget.remainingDeltaV(), 1e-9);

        var insufficient = ManeuverBudget.estimate(propulsion, List.of(expired, earlier, selected, later), later, 2);
        assertFalse(insufficient.supplied());
        assertEquals(capacity - 850, insufficient.remainingDeltaV(), 1e-9);
        assertEquals((1_000 * Math.exp(-350 / 5_000.0) - 900) / 2, insufficient.seconds(), 1e-9);
    }

    @Test
    public void earlierBurnsCanExhaustTheBatteryBeforeTheSelectedBurn() {
        var propulsion = new VacuumPropulsion(1_000, 100, 200,
                List.of(new Group(0, 100, new Drive(5_000, 0, 0, 2), new Drive(10_000, 0, 0, 1), 100)));
        var first = new Burn(10, new OrbitVector(90, 0, 0));
        var second = new Burn(20, new OrbitVector(20, 0, 0));
        var firstBudget = ManeuverBudget.estimate(propulsion, List.of(first, second), first, 0);
        var secondBudget = ManeuverBudget.estimate(propulsion, List.of(first, second), second, 0);
        assertTrue(secondBudget.supplied());
        assertEquals(200, firstBudget.electric(), 1e-9);
        assertEquals(0, secondBudget.electric(), 0);
        assertEquals(2_500 * Math.log1p(secondBudget.fuel() / (1_000 - firstBudget.fuel() - secondBudget.fuel())),
                20, 1e-9);
        assertEquals(firstBudget.remainingDeltaV() - 20, secondBudget.remainingDeltaV(), 1e-9);
    }
}
