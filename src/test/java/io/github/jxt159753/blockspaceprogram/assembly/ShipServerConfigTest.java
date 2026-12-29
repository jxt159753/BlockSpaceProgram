package io.github.jxt159753.blockspaceprogram.assembly;

import com.electronwill.nightconfig.core.CommentedConfig;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShipServerConfigTest {
    @Test
    public void padSupplyIsOptionalAndSupersedesTheWrenchConfig() {
        var config = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(config);
        assertEquals("full", config.get("flight.launch_fuel"));
        assertEquals(50.0, config.get("flight.fueling_rate"), 0);
        config.set("flight.launch_fuel", "supply");
        for (boolean legacy : new boolean[] {true, false}) {
            config.set("wrench.allow_refuel", legacy);
            ShipServerConfig.SPEC.correct(config);
            assertEquals("supply", config.get("flight.launch_fuel"));
            assertTrue(!config.contains("wrench.allow_refuel"));
        }
        assertTrue(ShipServerConfig.SPEC.isCorrect(config));
    }

    @Test
    public void chargingPolicyIsIndependentOfLaunchFuel() {
        var config = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(config);
        assertEquals("full", config.get("flight.launch_power"));
        assertEquals(5000.0, config.get("power.ground_charge_power"), 0);
        assertEquals(1.0, config.get("power.joules_per_fe"), 0);
        config.set("flight.launch_power", "supply");
        assertTrue(ShipServerConfig.SPEC.isCorrect(config));
        assertEquals("full", config.get("flight.launch_fuel"));
        config.set("flight.launch_power", "invalid");
        config.set("power.ground_charge_power", -1.0);
        ShipServerConfig.SPEC.correct(config);
        assertEquals("full", config.get("flight.launch_power"));
        assertTrue(config.<Double>get("power.ground_charge_power") >= 0);
    }

    @Test
    public void attitudeLimitsHaveDefaultsAndAcceptTheConfiguredRange() {
        var config = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(config);
        assertEquals(10.0, config.get("flight.attitude_stop_degrees"), 0);
        assertEquals(30.0, config.get("flight.attitude_rate_cap_degrees_per_second"), 0);

        config.set("flight.attitude_stop_degrees", 0.1);
        config.set("flight.attitude_rate_cap_degrees_per_second", 180.0);
        assertTrue(ShipServerConfig.SPEC.isCorrect(config));
    }

    @Test
    public void recoveryAndFinTuningApplyToExistingServerConfigs() {
        var config = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(config);
        assertEquals(4_000.0, config.get("aerodynamics.grid_fin_reference_mass"), 0);
        assertEquals(4.0, config.get("aerodynamics.grid_fin_max_control_multiplier"), 0);
        assertEquals(2.5, config.get("recovery.coast_lookahead_seconds"), 0);
        assertEquals(1.0, config.get("recovery.turn_seconds"), 0);
        config.set("aerodynamics.grid_fin_max_control_multiplier", 1.0);
        config.set("recovery.coast_lookahead_seconds", 0.0);
        config.set("recovery.turn_seconds", 0.0);
        assertTrue(ShipServerConfig.SPEC.isCorrect(config));
    }

    @Test
    public void fillsMissingStarSystemSettings() {
        var config = CommentedConfig.inMemory();
        var starSystem = config.createSubConfig();
        starSystem.set("seed", "18");
        config.set("star_system", starSystem);

        ShipServerConfig.SPEC.correct(config);

        assertEquals("medium", config.get("star_system.orbit_spacing"));
        assertEquals("regular", config.get("star_system.orbit_shape"));
        assertEquals("18", config.get("star_system.seed"));
        assertTrue(ShipServerConfig.SPEC.isCorrect(config));
    }

    @Test
    public void onlyAcceptsSupportedMotherPlanetMapWidths() {
        var config = CommentedConfig.inMemory();
        ShipServerConfig.SPEC.correct(config);
        assertEquals(1024, config.getInt("surface_map.mother_planet_width"));
        for (int width : new int[] {512, 1024, 2048}) {
            config.set("surface_map.mother_planet_width", width);
            assertTrue(ShipServerConfig.SPEC.isCorrect(config));
        }
        config.set("surface_map.mother_planet_width", 1025);
        ShipServerConfig.SPEC.correct(config);
        assertEquals(1024, config.getInt("surface_map.mother_planet_width"));
    }
}
