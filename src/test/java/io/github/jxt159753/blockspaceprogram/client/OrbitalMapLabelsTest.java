package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Priority;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitalMapLabels.Request;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.Test;

public class OrbitalMapLabelsTest {
    private static final Rect VIEW = new Rect(0, 0, 120, 100);

    @Test
    public void aNodeDisplacesAnOverlappingApsisAndBodyName() {
        var shared = Rect.at(26, 29, 22, 9);
        var node = new Request(Component.literal("Node"), Priority.NODE, -1, List.of(shared));
        var apsis = new Request(Component.literal("Pe"), Priority.APSIS, -1, List.of(shared));
        var body = new Request(Component.literal("Body"), Priority.BODY, -1, List.of(shared));
        var placed = OrbitalMapLabels.place(VIEW, List.of(body, apsis, node), List.of(), rect -> false);
        assertEquals(List.of("Node"), placed.stream().map(label -> label.text().getString()).toList());
    }

    @Test
    public void aBodyNameMovesAwayFromItsSphereAndTheOrbitLine() {
        var globe = Rect.at(30, 30, 30, 30);
        var crossesOrbit = Rect.at(35, 65, 30, 9);
        var free = Rect.at(68, 41, 30, 9);
        var body = new Request(Component.literal("Body"), Priority.BODY, -1, List.of(globe, crossesOrbit, free));
        var placed = OrbitalMapLabels.place(VIEW, List.of(body), List.of(globe), crossesOrbit::overlaps);
        assertEquals(free, placed.getFirst().bounds());
    }

    @Test
    public void aMarkerPrefersOpenSpaceButStaysNearItsAnchorWhenCrowded() {
        var positions = OrbitalMapLabels.around(Rect.at(55, 45, 5, 5), 12, 9);
        var label = new Request(Component.literal("Pe"), Priority.APSIS, -1, positions);
        var open = OrbitalMapLabels.place(VIEW, List.of(label), List.of(), positions.getFirst()::overlaps);
        assertEquals(positions.get(1), open.getFirst().bounds());
        var crowded = OrbitalMapLabels.place(VIEW, List.of(label), List.of(), rect -> true);
        assertEquals(positions.getFirst(), crowded.getFirst().bounds());
    }

    @Test
    public void aSelectedNodeCanUseADiagonalWhenItsHandlesFillTheFourSides() {
        var anchor = Rect.at(45, 45, 7, 7);
        var positions = OrbitalMapLabels.around(anchor, 15, 9);
        var handles = List.of(Rect.at(46, 60, 4, 4), Rect.at(60, 46, 4, 4),
                Rect.at(46, 30, 4, 4), Rect.at(35, 46, 4, 4));
        var node = new Request(Component.literal("Node"), Priority.NODE, -1, positions);
        var placed = OrbitalMapLabels.place(VIEW, List.of(node), handles, rect -> false);
        assertEquals(Rect.at(57, 57, 15, 9), placed.getFirst().bounds());
    }

    @Test
    public void identicalShortLabelsKeepTheirOwnMarkerRequests() {
        var firstPosition = Rect.at(12, 12, 16, 9);
        var secondPosition = Rect.at(60, 12, 16, 9);
        var entry = new Request(Component.literal("SOI"), Priority.SOI, -1, List.of(firstPosition));
        var exit = new Request(Component.literal("SOI"), Priority.SOI, -1, List.of(firstPosition, secondPosition));

        var placed = OrbitalMapLabels.place(VIEW, List.of(entry, exit), List.of(), rect -> false);

        assertSame(entry, placed.get(0).request());
        assertSame(exit, placed.get(1).request());
        assertEquals(secondPosition, placed.get(1).bounds());
    }
}
