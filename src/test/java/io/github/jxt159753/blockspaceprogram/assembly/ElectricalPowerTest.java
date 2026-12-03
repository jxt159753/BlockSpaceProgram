package io.github.jxt159753.blockspaceprogram.assembly;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ElectricalPowerTest {
    private static final double EPSILON = 1e-10;

    @Test
    public void surplusFillsInProportionToFreeSpaceAndDiscardsTheRest() {
        var allocation = ElectricalPower.allocate(80, 100, 20, 50);
        assertTrue(allocation.controlPowered());
        assertEquals(1, allocation.deviceScale(), 0);
        double[] stored = {60, 20, 0};
        double[] capacity = {100, 100, 0};
        ElectricalPower.balance(stored, capacity, (100 - 20 - 50) * 2);
        assertArrayEquals(new double[]{80, 60, 0}, stored, EPSILON);
        ElectricalPower.balance(stored, capacity, (100 - 20 - 50) * 3);
        assertArrayEquals(capacity, stored, 0);
    }

    @Test
    public void deficitDrainsInProportionToStoredCharge() {
        var allocation = ElectricalPower.allocate(100, 20, 10, 60);
        assertEquals(1, allocation.deviceScale(), 0);
        var stored = new double[]{25, 75};
        ElectricalPower.balance(stored, new double[]{100, 100}, (20 - 10 - 60));
        assertArrayEquals(new double[]{12.5, 37.5}, stored, EPSILON);
    }

    @Test
    public void scalesElectricThrustAndFlowForThePartOfAStepAfterDepletion() {
        var flow = new PropellantFlow(1);
        flow.reset(50, 100);
        flow.addFuel(0, 10);
        flow.addEngine(0, 2, 200);
        assertEquals(0.5, flow.nextSegment(1, 100, 0, 0), 0);
        assertEquals(2, flow.flowRate(), 0);
        flow.consume(0.5);
        assertEquals(0.5, flow.nextSegment(0.5, 100, 0, 0), 0);
        assertEquals(0.5, flow.allocation().deviceScale(), 0);
        assertEquals(1, flow.flowRate(), 0);
        flow.consume(0.5);
        assertEquals(8.5, flow.fuel(0), 0);
        assertEquals(0, flow.electric(), 0);
    }

    @Test
    public void suppliesTheProbeBeforeOtherLoads() {
        var allocation = ElectricalPower.allocate(0, 60, 20, 80);
        assertTrue(allocation.controlPowered());
        assertEquals(20, allocation.controlDraw(), 0);
        assertEquals(0.5, allocation.deviceScale(), 0);
        allocation = ElectricalPower.allocate(0, 15, 20, 80);
        assertFalse(allocation.controlPowered());
        assertEquals(15, allocation.controlDraw(), 0);
        assertEquals(0, allocation.deviceScale(), 0);
        assertTrue(ElectricalPower.allocate(0, 20, 20, 80).controlPowered());
    }

    @Test
    public void emptyBankWithoutGenerationCannotRunElectricalEquipment() {
        var allocation = ElectricalPower.allocate(0, 0, 20, 50);
        assertFalse(allocation.controlPowered());
        assertEquals(0, allocation.controlDraw(), 0);
        assertEquals(0, allocation.deviceScale(), 0);
    }

    @Test
    public void wheelDrawUsesTheLargestAxisMagnitude() {
        assertEquals(25, ElectricalPower.wheelDemand(25, 0, -1, 0), 0);
        assertEquals(12.5, ElectricalPower.wheelDemand(25, 0.5, -0.5, 0), 0);
        assertEquals(0, ElectricalPower.wheelDemand(25, 0, 0, 0), 0);
    }
}
