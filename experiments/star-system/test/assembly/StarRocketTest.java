package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ReferenceRocket.Stage;
import io.github.jxt159753.blockspaceprogram.orbit.StarScaleTest;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class StarRocketTest {
    @BeforeClass
    public static void initialize() {
        ShipStagingFixture.bootstrap();
    }

    @Test
    public void wikiMoonLanderAfterParkingOrbit() throws IOException {
        var lower = new Stage("combustion_chamber", Map.of("fuel_tank", 16, "separation_interface", 1, "nozzle_segment", 1));
        var upper = new Stage("combustion_chamber", Map.of("fuel_tank", 10, "minecraft:iron_bars", 8, "command_seat", 1,
                "parachute", 1, "nozzle_segment", 1));
        var performance = new ReferenceRocket(List.of(lower, upper)).performance();
        assertEquals(1825, performance.getFirst().wetMass(), 0);
        double dry = performance.getLast().wetMass() - 500;
        // The wiki records 404.2 kg of propellant after one launch.
        double available = 260 * 9.80665 * Math.log((dry + 404.2) / dry);
        double full = performance.stream().mapToDouble(StagePerformance::deltaV).sum();
        for (String scale : List.of("A", "B")) {
            double injection = StarScaleTest.injection(StarScaleTest.system(scale, 0, 0), 1.5);
            System.out.printf(Locale.ROOT, "%s lunar: dry upper %.1f kg; steps %.3f + %.3f; full %.3f; "
                    + "after parking %.3f; after injection %.3f m/s%n", scale, dry,
                    performance.getFirst().deltaV(), performance.getLast().deltaV(), full, available, available - injection);
            assertTrue(available > injection);
        }
    }

    @Test
    public void compareFullTanksToInjectionAfterAscent() throws IOException {
        for (int size : List.of(1, 9)) {
            var booster = new Stage(size == 1 ? "small_engine" : "large_engine",
                    Map.of("fuel_tank", size == 1 ? 1 : 27, "separation_interface", 1));
            var payload = new Stage("small_engine", Map.of("fuel_tank", size, "command_seat", 1));
            var performance = new ReferenceRocket(List.of(booster, payload)).performance();
            assertEquals(2, performance.size());
            for (var stage : performance) {
                assertTrue(stage.thrustToWeight() > 1);
                assertTrue(stage.burnTime() > 0);
            }
            if (size == 1) {
                assertEquals(320 * 9.80665 * Math.log(115.0 / 65), performance.getLast().deltaV(), 1e-6);
            }
            double dv = performance.stream().mapToDouble(StagePerformance::deltaV).sum();
            for (String scale : List.of("A", "B")) {
                double injection = StarScaleTest.injection(StarScaleTest.system(scale, 0, 0), 1.5);
                System.out.printf(Locale.ROOT, "%s %d top tanks: wet %.1f kg; liftoff TWR %.2f; stages %.3f + %.3f; "
                        + "delta-v %.3f; max ascent cost %.3f m/s%n", scale, size, performance.getFirst().wetMass(),
                        performance.getFirst().thrustToWeight(), performance.getFirst().deltaV(),
                        performance.getLast().deltaV(), dv, dv - injection);
                assertTrue(dv - injection > 1000);
            }
        }
    }
}
