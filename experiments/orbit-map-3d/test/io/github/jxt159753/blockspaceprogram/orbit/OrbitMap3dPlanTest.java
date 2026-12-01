package io.github.jxt159753.blockspaceprogram.orbit;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class OrbitMap3dPlanTest {
    @Test
    public void farHohmannShowsAPatchedReturnBeyondAnHour() {
        var scene = OrbitMap3dScenario.transfer();
        var plan = OrbitMap3dPlan.calculate(scene.system(), scene.ship(), 0, scene.burns());
        var centers = plan.legs().stream().filter(OrbitMap3dPlan.Leg::planned).map(OrbitMap3dPlan.Leg::center).toList();
        int encounter = centers.indexOf(OrbitalSystem.MOON);
        assertTrue(plan.markers().toString(), encounter > 0);
        assertTrue(plan.markers().toString(), centers.subList(encounter, centers.size()).contains(OrbitalSystem.MOTHER_PLANET));
        assertTrue(plan.legs().getLast().to() > 3_600);
        for (int index = 1; index < plan.legs().size(); index++) {
            var before = plan.legs().get(index - 1);
            var after = plan.legs().get(index);
            assertEquals(before.to(), after.from(), 1e-8);
            assertEquals(0, before.points().getLast().distanceTo(after.points().getFirst()), 1e-5);
        }
    }

    @Test
    public void loadSceneHasEightChainedBurnsAndOneFullFinalOrbit() {
        var scene = OrbitMap3dScenario.load();
        var plan = OrbitMap3dPlan.calculate(scene.system(), scene.ship(), 0, scene.burns().reversed());
        assertEquals(scene.burns(), plan.nodes().stream().map(OrbitMap3dPlan.Node::burn).toList());
        assertEquals(19, scene.otherShips().size());
        var last = plan.legs().getLast();
        assertEquals(0, last.points().getFirst().distanceTo(last.points().getLast()), 1e-6);
    }

    @Test
    public void parkingCoastCoversOneCompleteOrbit() {
        var scene = OrbitMap3dScenario.picking();
        var orbit = scene.ship();
        double mu = scene.system().body(orbit.center()).gravitationalParameter();
        var plan = OrbitMap3dPlan.calculate(scene.system(), orbit, 0, List.of());
        assertEquals(1, plan.legs().size());
        var leg = plan.legs().getFirst();
        assertEquals(orbit.elements().period(mu), leg.to(), 1e-8);
        assertEquals(0, leg.points().getFirst().distanceTo(leg.points().getLast()), 1e-6);
    }
}
