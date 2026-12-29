package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping.XAxis.NONE;
import static org.junit.Assert.*;

public class PadTopologyTest {
    private final PadTopology.Cache cache = new PadTopology.Cache();
    private final BlockPos start = new BlockPos(15, 70, 2);
    private final Set<BlockPos> loaded = new HashSet<>(Set.of(start));

    private PadTopology next(BlockPos... connected) {
        cache.nextTick();
        return cache.resolve(start, NONE, loaded::contains, () -> new LinkedHashSet<>(List.of(connected)));
    }

    @Test
    public void removingAndReplacingABridgeSplitsAndJoinsTheNetwork() {
        var bridge = start.above();
        var far = bridge.east();
        loaded.addAll(List.of(bridge, far));
        var joined = next(start, bridge, far);
        assertSame(joined, next(start, bridge, far));
        loaded.remove(bridge);
        var split = next(start);
        assertEquals(Set.of(start), split.cells);
        assertSame(split, next(start));
        loaded.add(bridge);
        assertEquals(Set.of(start, bridge, far), next(start, bridge, far).cells);
    }

    @Test
    public void losingAndRegainingAnAdjacentChunkRechecksBothSidesOfTheBoundary() {
        var east = start.east();
        var westOnly = next(start);
        loaded.add(east);
        var both = next(start, east);
        assertEquals(Set.of(start, east), both.cells);
        assertSame(both, next(start, east));
        loaded.remove(east);
        assertEquals(westOnly.cells, next(start).cells);
        loaded.add(east);
        assertEquals(both.cells, next(start, east).cells);
    }

    @Test
    public void wrappingChangesExposedNeighborsEvenIfTheMemberCellsDidNotChange() {
        var wrapping = new WorldWrapping.XAxis(32);
        var across = new BlockPos(-16, 70, 2);
        var flat = next(start);
        cache.nextTick();
        var folded = cache.resolve(start, wrapping, loaded::contains, () -> Set.of(start));
        assertNotSame(flat, folded);
        assertTrue(faces(folded).contains(new Face(across, Direction.WEST)));
        assertFalse(faces(folded).contains(new Face(start.east(), Direction.WEST)));
        loaded.add(across);
        cache.nextTick();
        var joined = cache.resolve(start, wrapping, loaded::contains, () -> Set.copyOf(loaded));
        assertEquals(across, joined.first);
        assertEquals(10, faces(joined).size());
        assertFalse(faces(joined).contains(new Face(across, Direction.WEST)));
        assertFalse(faces(joined).contains(new Face(start, Direction.EAST)));
    }

    @Test
    public void differentSidesOfOneSourceStayDistinctAndABudgetCanStopTheVisitEarly() {
        var corner = start.east().south();
        loaded.addAll(List.of(start.south(), start.east()));
        var layout = next(start, start.south(), start.east());
        var faces = faces(layout);
        assertEquals(14, faces.size());
        assertEquals(List.of(new Face(corner, Direction.WEST), new Face(corner, Direction.NORTH)),
                faces.stream().filter(face -> face.pos.equals(corner)).toList());
        var visits = new ArrayList<Face>();
        layout.visitBoundary((pos, side) -> {
            visits.add(new Face(pos, side));
            return visits.size() == 2;
        });
        assertEquals(List.of(new Face(start.below(), Direction.UP), new Face(start.above(), Direction.DOWN)), visits);
        assertSame(layout, next(start, start.south(), start.east()));
        assertEquals(faces, faces(layout));
    }

    @Test
    public void aDifferentStartingContactOrAnIdleTickForcesAFreshScan() {
        var west = start.west();
        loaded.add(west);
        var original = next(start, west);
        cache.nextTick();
        var moved = cache.resolve(west, NONE, loaded::contains, () -> Set.copyOf(loaded));
        assertNotSame(original, moved);
        assertEquals(west, moved.first);
        cache.nextTick();
        cache.nextTick();
        assertNotSame(moved, cache.resolve(west, NONE, loaded::contains, () -> Set.copyOf(loaded)));
    }

    @Test
    public void retentionLimitAppliesAcrossNetworksAndDoesNotTruncateUncachedVisits() {
        int limit = PadTopology.Cache.CELL_LIMIT;
        for (int x = 1; x < limit; x++) loaded.add(start.east(x));
        var first = cache.resolve(start, NONE, loaded::contains, () -> Set.copyOf(loaded));
        var other = start.north(3);
        var uncached = cache.resolve(other, NONE, other::equals, () -> Set.of(other));
        assertEquals(6, faces(uncached).size());
        cache.nextTick();
        assertSame(first, cache.resolve(start, NONE, loaded::contains, () -> Set.copyOf(loaded)));
        assertNotSame(uncached, cache.resolve(other, NONE, other::equals, () -> Set.of(other)));
        loaded.add(start.east(limit));
        var oversized = next(loaded.toArray(BlockPos[]::new));
        assertEquals(4 * (limit + 1) + 2, faces(oversized).size());
        assertNotSame(oversized, next(loaded.toArray(BlockPos[]::new)));
        loaded.clear();
        loaded.add(other);
        cache.nextTick();
        var small = cache.resolve(other, NONE, loaded::contains, () -> Set.of(other));
        cache.nextTick();
        assertSame(small, cache.resolve(other, NONE, loaded::contains, () -> Set.of(other)));
    }

    private record Face(BlockPos pos, Direction side) {}

    private static List<Face> faces(PadTopology layout) {
        var result = new ArrayList<Face>();
        layout.visitBoundary((pos, side) -> {
            result.add(new Face(pos, side));
            return false;
        });
        return result;
    }
}
