package io.github.jxt159753.blockspaceprogram.orbit;

import static io.github.jxt159753.blockspaceprogram.orbit.EvaFlight.Access.*;
import static io.github.jxt159753.blockspaceprogram.orbit.EvaFlight.Atmosphere.*;
import static org.junit.Assert.*;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import net.minecraft.world.level.GameType;
import org.junit.Test;

public class EvaFlightTest {
    @Test
    public void requiresASealedSuitOnlyInSurvivalEvenWhenFlightIsFree() {
        assertEquals(FREE, EvaFlight.access(true, false, false, Double.POSITIVE_INFINITY, 2));
        assertEquals(VACUUM, EvaFlight.atmosphere(GameType.SURVIVAL, true, null, 80));
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.ADVENTURE, true, null, 80));
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.CREATIVE, true, null, 80));
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.SPECTATOR, true, null, 80));
    }

    @Test
    public void usesTheLocalAtmosphereAtEyeHeightAndLeavesUnknownDimensionsAlone() {
        var home = new PlanetFlightProperties(63, 60000, 9.8, 1.225, 4000, 1000);
        var moon = new PlanetFlightProperties(63, 12000, 1.6, 0, 0, 1000);
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.SURVIVAL, false, null, 5000));
        assertEquals(AIR, EvaFlight.atmosphere(GameType.SURVIVAL, false, home, 4062.99));
        assertEquals(VACUUM, EvaFlight.atmosphere(GameType.SURVIVAL, false, home, 4063));
        assertEquals(VACUUM, EvaFlight.atmosphere(GameType.SURVIVAL, false, moon, 63));
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.ADVENTURE, false, moon, 63));
        assertEquals(UNAFFECTED, EvaFlight.atmosphere(GameType.CREATIVE, false, home, 63));
    }

    @Test
    public void shipSeatsSupplyOxygenInVacuumUntilDismount() {
        assertTrue(VACUUM.suppliesOxygen(true, true));
        assertTrue(VACUUM.suppliesOxygen(true, false));
        assertFalse(VACUUM.suppliesOxygen(false, true));
        assertFalse(UNAFFECTED.suppliesOxygen(true, true));
        assertTrue(AIR.suppliesOxygen(false, true));
        assertFalse(AIR.suppliesOxygen(false, false));
    }

    @Test
    public void oxygenLastsForTheFullCapacityAndWarnsAtOneFifth() {
        var oxygen = new SuitOxygen(600, 600);
        for (int seconds = 600; seconds > 0; seconds--) {
            assertEquals(seconds, oxygen.seconds());
            assertEquals(seconds <= 120, oxygen.low());
            oxygen = oxygen.consumeSecond();
        }
        assertEquals(0, oxygen.seconds());
        assertEquals(0, oxygen.consumeSecond().seconds());
    }

    @Test
    public void oxygenIsBoundedAfterRefillAndCapacityChanges() {
        var tank = new SuitOxygen(-1, 35);
        assertEquals(0, tank.seconds());
        assertEquals(10, tank.refill(10).seconds());
        assertEquals(35, tank.refill(60).seconds());
        assertEquals(35, new SuitOxygen(600, 35).seconds());
        assertEquals(0, new SuitOxygen(1, 1).consumeSecond().seconds());
    }

    @Test
    public void distinguishesOrbitalCabinsLowGravityAndUnknownDimensions() {
        assertEquals(FREE, EvaFlight.access(true, true, true, Double.POSITIVE_INFINITY, 2));
        assertEquals(FREE, EvaFlight.access(true, false, false, Double.POSITIVE_INFINITY, 2));
        assertEquals(POWERED, EvaFlight.access(true, true, false, Double.POSITIVE_INFINITY, 2));
        assertEquals(POWERED, EvaFlight.access(false, true, false, 1.6, 2));
        assertEquals(POWERED, EvaFlight.access(false, true, false, 2, 2));
        assertEquals(NONE, EvaFlight.access(false, false, true, 9.8, 2));
        assertEquals(NONE, EvaFlight.access(false, false, false, Double.POSITIVE_INFINITY, 2));
    }

    @Test
    public void chargingBudgetAppliesAcrossCallsAndSimulations() {
        var input = new JetpackItem.Intake();
        assertEquals(20, input.receive(15, 90, 100, 20, true));
        assertEquals(13, input.receive(15, 13, 100, 20, false));
        assertEquals(7, input.receive(15, 90, 100, 20, true));
        assertEquals(7, input.receive(15, 90, 100, 20, false));
        assertEquals(0, input.receive(15, 1, 100, 20, false));
        assertEquals(4, input.receive(16, 90, 4, 20, false));
        assertEquals(0, input.receive(17, -1, 100, 20, false));
    }

    @Test
    public void fractionalChargingCarriesAcrossTicksEvenWhenTheChargerOnlySimulatesFirst() {
        for (double joulesPerFe : new double[]{1, 3, 7.5, 12.5, 25, 400}) {
            var input = new JetpackItem.Intake();
            int received = 0;
            for (int tick = 0; tick < 60; tick++) {
                int limit = JetpackItem.chargeLimit(tick, 400, joulesPerFe);
                int available = input.receive(tick, 100, 100, limit, true);
                assertEquals(available, input.receive(tick, 100, 100, limit, true));
                if (available > 0) {
                    received += input.receive(tick, 1, 100, limit, false);
                    received += input.receive(tick, 100, 100, limit, false);
                    assertEquals(0, input.receive(tick, 100, 100, limit, true));
                }
                assertEquals((int) ((tick + 1) * 20 / joulesPerFe), received);
            }
            assertEquals(1_200, received * joulesPerFe, 0);
        }
    }

    @Test
    public void idleTimeCannotBeBankedForABurst() {
        var input = new JetpackItem.Intake();
        assertEquals(0, input.receive(0, 100, 100, JetpackItem.chargeLimit(0, 400, 80), true));
        int limit = JetpackItem.chargeLimit(10_003, 400, 80);
        assertEquals(1, input.receive(10_003, 100, 100, limit, false));
        assertEquals(0, input.receive(10_003, 100, 100, limit, false));
        assertEquals(0, input.receive(10_004, 100, 100, JetpackItem.chargeLimit(10_004, 0, 80), false));
        assertEquals(Integer.MAX_VALUE, JetpackItem.chargeLimit(Integer.MIN_VALUE, 1e9, 1e-6));
    }

    @Test
    public void loweredCapacityAndBadComponentsAreBounded() {
        assertEquals(200, JetpackItem.clamp(500, 200), 0);
        assertEquals(0, JetpackItem.clamp(Double.NaN, 36000), 0);
        assertEquals(0, JetpackItem.clamp(-3, 36000), 0);
    }
}
