package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;

import io.github.jxt159753.blockspaceprogram.assembly.StorageTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.assembly.StorageTankLayout.Tank;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.Test;

public class StorageTankLayoutTest {
    private static final Cell ORIGIN = new Cell(0, 0, 0);
    private static final int CAPACITY_PER_BLOCK = 8_000;

    @Test
    public void solidThreeByThreeByFourIsOneTank() {
        var tank = new Tank(ORIGIN, 3, 4);
        var result = partition(cells(tank));
        assertEquals(List.of(tank), result);
        assertEquals(288_000, result.getFirst().blocks() * CAPACITY_PER_BLOCK);
    }

    @Test
    public void rowOfFourSplitsIntoFourOneBlockTanks() {
        var positions = Set.of(ORIGIN, ORIGIN.offset(1, 0, 0), ORIGIN.offset(2, 0, 0), ORIGIN.offset(3, 0, 0));
        var result = partition(positions);
        assertEquals(4, result.size());
        assertEquals(positions, new HashSet<>(result.stream().map(Tank::origin).toList()));
        result.forEach(tank -> assertEquals(1, tank.blocks()));
    }

    @Test
    public void widestBaseWinsEvenWhenACornerIsTaller() {
        var base = new Tank(ORIGIN, 2, 2);
        var corner = new Tank(ORIGIN.offset(1, 2, 1), 1, 1);
        var positions = cells(base);
        positions.add(corner.origin());
        assertEquals(List.of(base, corner), partition(positions));
    }

    @Test
    public void oversizeTankSplitsAtTheHeightLimit() {
        var original = new Tank(ORIGIN, 3, 33);
        assertEquals(List.of(new Tank(ORIGIN, 3, 32), new Tank(ORIGIN.offset(0, 32, 0), 3, 1)),
                partition(cells(original)));
    }

    @Test
    public void removalUsesTheOriginalFuelHeight() {
        var original = new Tank(ORIGIN, 3, 4);
        var withoutTop = cells(original);
        withoutTop.remove(ORIGIN.offset(0, 3, 0));
        var topSplit = partition(withoutTop);
        assertEquals(new Tank(ORIGIN, 3, 3), topSplit.getFirst());
        assertEquals(9_000, retained(original, topSplit.getFirst(), 9_000));
        assertEquals(0, topSplit.stream().skip(1).mapToInt(tank -> retained(original, tank, 9_000)).sum());

        var withoutBottom = cells(original);
        withoutBottom.remove(ORIGIN);
        var bottomSplit = partition(withoutBottom);
        assertEquals(new Tank(ORIGIN.offset(0, 1, 0), 3, 3), bottomSplit.getFirst());
        assertEquals(0, retained(original, bottomSplit.getFirst(), 9_000));
        assertEquals(8_000, bottomSplit.stream().mapToInt(tank -> retained(original, tank, 9_000)).sum());
        withoutBottom.stream().filter(cell -> cell.y() == 0)
                .forEach(cell -> assertEquals(1_000, original.amountAt(cell, 9_000, CAPACITY_PER_BLOCK)));
    }

    @Test
    public void partialLayersConserveIndivisibleMillibuckets() {
        var original = new Tank(ORIGIN, 3, 4);
        assertEquals(72_005, retained(original, original, 72_005));
        assertEquals(1, original.amountAt(ORIGIN.offset(1, 1, 1), 72_005, CAPACITY_PER_BLOCK));
        assertEquals(0, original.amountAt(ORIGIN.offset(1, 1, 2), 72_005, CAPACITY_PER_BLOCK));
    }

    @Test
    public void connectedBlocksWithDifferentFluidsKeepSeparateTanks() {
        var base = new Tank(ORIGIN, 2, 1);
        var upper = new Tank(ORIGIN.offset(0, 1, 0), 2, 1);
        var positions = cells(new Tank(ORIGIN, 2, 2));
        var wet = new HashMap<Cell, String>();
        wet.put(base.origin(), "fuel");
        wet.put(upper.origin(), "other_fuel");
        assertEquals(List.of(base, upper), StorageTankLayout.partition(positions, 32, wet, Objects::equals));
        wet.remove(upper.origin());
        assertEquals(List.of(new Tank(ORIGIN, 2, 2)), StorageTankLayout.partition(positions, 32, wet, Objects::equals));
    }

    private static int retained(Tank source, Tank destination, int amount) {
        return cells(destination).stream().mapToInt(cell -> source.amountAt(cell, amount, CAPACITY_PER_BLOCK)).sum();
    }

    private static Set<Cell> cells(Tank tank) {
        var cells = new HashSet<Cell>();
        tank.forEach(cells::add);
        return cells;
    }

    private static List<Tank> partition(Set<Cell> cells) {
        return StorageTankLayout.partition(cells, 32, Map.of(), Objects::equals);
    }
}
