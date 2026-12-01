package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.BitSet;
import org.junit.Test;

import static org.junit.Assert.*;

public class FuelTransferTest {
    @Test
    public void movedFuelIsConservedAndLimitedByRoom() {
        double[] fuel = {180, 20, 100, 98};
        var transfer = transfer(new int[]{0, 0, 2, 2}, new double[]{200, 100, 100, 100}, fuel, new BitSet());
        assertTrue(transfer.start(transfer.reading(0).layout(), 0, 2));
        assertEquals(2, transfer.tick(5, (node, value) -> fuel[node] = value), 1e-10);
        assertArrayEquals(new double[]{178, 20, 100, 100}, fuel, 1e-10);
        assertNull(transfer.order());
    }

    @Test
    public void sourceRunsEmptyAcrossMultipleTanksAndDamagedTanksCannotReceive() {
        double[] fuel = {3, 1, 0, 0};
        var damage = new BitSet();
        damage.set(2);
        var transfer = transfer(new int[]{0, 0, 2, 2}, new double[]{10, 10, 10, 10}, fuel, damage);
        assertTrue(transfer.start(transfer.reading(0).layout(), 0, 2));
        assertEquals(4, transfer.tick(5, (node, value) -> fuel[node] = value), 1e-10);
        assertArrayEquals(new double[]{0, 0, 0, 4}, fuel, 1e-10);
        assertEquals(10, transfer.reading(0).segments().get(1).capacity(), 1e-10);
        assertNull(transfer.order());
    }

    @Test
    public void latestValidRequestReplacesOrderAndStaleRequestsCannotChangeIt() {
        var transfer = transfer(new int[]{0, 1, 2}, new double[]{10, 10, 10}, new double[]{5, 5, 5}, new BitSet());
        long layout = transfer.reading(0).layout();
        assertTrue(transfer.start(layout, 0, 1));
        assertTrue(transfer.start(layout, 2, 0));
        assertFalse(transfer.start(layout, 2, 2));
        assertFalse(transfer.start(layout - 1, 0, 1));
        assertFalse(transfer.stop(layout - 1));
        assertEquals(new FuelTransfer.Order(2, 0), transfer.order());
        assertTrue(transfer.stop(layout));
        assertNull(transfer.order());
    }

    @Test
    public void aSplitPreservesOnlyOrdersWithBothEndpointsInTheSameFragment() {
        var order = new FuelTransfer.Order(0, 3);
        var retained = transfer(new int[]{0, 1}, new double[]{10, 10}, new double[]{0, 4}, new BitSet());
        retained.inherit(order, new int[]{1, -1, -1, 0});
        assertEquals(new FuelTransfer.Order(1, 0), retained.order());

        var cut = transfer(new int[]{0}, new double[]{10}, new double[]{4}, new BitSet());
        cut.inherit(order, new int[]{0, -1, -1, -1});
        assertNull(cut.order());
        assertEquals(4, cut.reading(0).segments().getFirst().fuel(), 1e-10);
    }

    @Test
    public void theDefaultRateMovesFiveHundredKgInOneHundredTicks() {
        double[] fuel = {800, 300};
        var transfer = transfer(new int[]{0, 1}, new double[]{800, 800}, fuel, new BitSet());
        assertTrue(transfer.start(transfer.reading(0).layout(), 0, 1));
        for (int tick = 0; tick < 100; tick++) {
            assertEquals(5, transfer.tick(100.0 / 20, (node, value) -> fuel[node] = value), 1e-10);
        }
        assertArrayEquals(new double[]{300, 800}, fuel, 1e-10);
        assertNull(transfer.order());
    }

    private static FuelTransfer transfer(int[] groups, double[] capacities, double[] fuel, BitSet damage) {
        return new FuelTransfer(groups, new int[groups.length], capacities, fuel, damage);
    }
}
