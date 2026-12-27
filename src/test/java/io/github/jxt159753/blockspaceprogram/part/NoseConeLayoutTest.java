package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Fit;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Issue;
import io.github.jxt159753.blockspaceprogram.part.NoseConeLayout.Mount;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class NoseConeLayoutTest {
    private static final Cell MARKER = new Cell(10, 1, -5);

    @Test
    public void fitsOddAndEvenSolidSquares() {
        for (int size : new int[]{1, 2, 3, 5}) {
            var layer = rectangle(size, size);
            var fit = NoseConeLayout.fit(Set.of(MARKER), layer::contains, (from, to) -> true).get(MARKER);
            double offset = size % 2 == 0 ? 1 : 0.5;
            assertEquals(new Fit(MARKER.x() + offset, 1, MARKER.z() + offset, size, Issue.NONE), fit);
        }
    }

    @Test
    public void bypassesNeitherCutsNorHoles() {
        var layer = rectangle(3, 3);
        var booster = new Cell(MARKER.x() + 2, 1, MARKER.z());
        layer.add(below(booster));
        var fits = NoseConeLayout.fit(Set.of(MARKER, booster), layer::contains,
                (from, to) -> !from.equals(below(booster)) && !to.equals(below(booster)));
        assertEquals(3, fits.get(MARKER).diameter(), 0);
        assertEquals(new Fit(booster.x() + 0.5, 1, booster.z() + 0.5, 1, Issue.NONE), fits.get(booster));
        layer.remove(below(booster));
        layer.remove(new Cell(MARKER.x() - 1, 0, MARKER.z() + 1));
        assertEquals(Issue.IRREGULAR, NoseConeLayout.fit(Set.of(MARKER), layer::contains, (a, b) -> true)
                .get(MARKER).issue());
    }

    @Test
    public void fallsBackForRectangularOffCenterAndDuplicateMarkers() {
        assertEquals(Issue.IRREGULAR, NoseConeLayout.fit(Set.of(MARKER), rectangle(3, 4)::contains,
                (a, b) -> true).get(MARKER).issue());
        var edge = new Cell(MARKER.x() + 1, 1, MARKER.z());
        var layer = rectangle(3, 3);
        assertEquals(new Fit(edge.x() + 0.5, 1, edge.z() + 0.5, 1, Issue.OFF_CENTER),
                NoseConeLayout.fit(Set.of(edge), layer::contains, (a, b) -> true).get(edge));
        var duplicates = NoseConeLayout.fit(Set.of(MARKER, edge), layer::contains, (a, b) -> true);
        assertTrue(duplicates.values().stream().allMatch(fit -> fit.diameter() == 1 && fit.issue() == Issue.MULTIPLE));
    }

    @Test
    public void anIncrementalFitStillCountsOtherMarkersAndTracksTheLayerBoundary() {
        var layer = rectangle(3, 3);
        var other = new Cell(MARKER.x() + 1, MARKER.y(), MARKER.z());
        var markers = Set.of(MARKER, other);
        var match = NoseConeLayout.match(Set.of(MARKER), markers::contains, layer::contains, (from, to) -> true)
                .get(MARKER);
        assertEquals(Issue.MULTIPLE, match.fit().issue());
        assertTrue(match.dependencies().contains(other));
        assertTrue(match.dependencies().contains(new Cell(MARKER.x() - 2, 0, MARKER.z())));
    }

    @Test
    public void shieldCentersOnOddSquaresAndEveryCenterCellOfEvenSquares() {
        for (int size : new int[]{1, 3, 4, 5}) {
            var layer = rectangle(size, size);
            int offset = size % 2 == 0 ? 1 : 0;
            for (int dx = 0; dx <= offset; dx++) {
                for (int dz = 0; dz <= offset; dz++) {
                    var marker = new Cell(MARKER.x() + dx, -1, MARKER.z() + dz);
                    var match = NoseConeLayout.match(Mount.SHIELD, Set.of(marker), marker::equals, layer::contains,
                            (a, b) -> true).get(marker);
                    double center = (1 + offset) * 0.5;
                    assertEquals(new Fit(MARKER.x() + center, -1, MARKER.z() + center, size, Issue.NONE), match.fit());
                    assertEquals(layer, match.layer());
                }
            }
        }
    }

    @Test
    public void shieldCoversFarthestCornerAndHonorsCutsAndOtherMarkers() {
        var marker = new Cell(0, -1, 0);
        var second = new Cell(2, -1, 0);
        var layer = Set.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(2, 0, 0), new Cell(0, 0, 1));
        var fit = NoseConeLayout.match(Mount.SHIELD, Set.of(marker), marker::equals, layer::contains,
                (a, b) -> true).get(marker);
        assertEquals(new Fit(0.5, -1, 0.5, 2 * Math.hypot(2.5, 0.5), Issue.NONE), fit.fit());
        assertTrue(fit.dependencies().contains(second));
        var markers = Set.of(marker, second);
        var duplicate = NoseConeLayout.match(Mount.SHIELD, Set.of(marker), markers::contains, layer::contains,
                (a, b) -> true).get(marker);
        assertEquals(NoseConeLayout.fallback(marker, Issue.MULTIPLE), duplicate.fit());
        var cut = NoseConeLayout.match(Mount.SHIELD, markers, markers::contains, layer::contains,
                (a, b) -> a.x() < 2 && b.x() < 2);
        assertEquals(2 * Math.hypot(1.5, 0.5), cut.get(marker).fit().diameter(), 0);
        assertEquals(NoseConeLayout.fallback(second, Issue.NONE), cut.get(second).fit());
        var square = rectangle(3, 3);
        var edge = new Cell(MARKER.x() + 1, -1, MARKER.z());
        var offCenter = NoseConeLayout.match(Mount.SHIELD, Set.of(edge), edge::equals, square::contains,
                (a, b) -> true).get(edge).fit();
        assertEquals(2 * Math.hypot(2.5, 1.5), offCenter.diameter(), 0);
        assertEquals(edge.x() + 0.5, offCenter.x(), 0);
    }

    private static Set<Cell> rectangle(int width, int length) {
        var layer = new HashSet<Cell>();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < length; z++) {
                layer.add(new Cell(MARKER.x() - (width - 1) / 2 + x, 0, MARKER.z() - (length - 1) / 2 + z));
            }
        }
        return layer;
    }

    private static Cell below(Cell marker) {
        return new Cell(marker.x(), marker.y() - 1, marker.z());
    }
}
