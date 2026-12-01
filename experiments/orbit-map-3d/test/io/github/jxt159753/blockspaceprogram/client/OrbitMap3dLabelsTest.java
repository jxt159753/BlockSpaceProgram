package io.github.jxt159753.blockspaceprogram.client;

import static org.junit.Assert.assertEquals;

import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dLabels.Priority;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dLabels.Rect;
import io.github.jxt159753.blockspaceprogram.client.OrbitMap3dLabels.Request;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.Test;

public class OrbitMap3dLabelsTest {
    private static final Rect VIEW = new Rect(0, 0, 120, 100);

    @Test
    public void aNodeDisplacesAnOverlappingApsisAndBodyName() {
        var shared = Rect.at(26, 29, 22, 9);
        var node = new Request(Component.literal("Node"), Priority.NODE, -1, List.of(shared));
        var apsis = new Request(Component.literal("Pe"), Priority.APSIS, -1, List.of(shared));
        var body = new Request(Component.literal("Body"), Priority.BODY, -1, List.of(shared));
        var placed = OrbitMap3dLabels.place(VIEW, List.of(body, apsis, node), List.of(), rect -> false);
        assertEquals(List.of("Node"), placed.stream().map(label -> label.text().getString()).toList());
    }

    @Test
    public void aBodyNameMovesAwayFromItsSphereAndTheOrbitLine() {
        var globe = Rect.at(30, 30, 30, 30);
        var crossesOrbit = Rect.at(35, 65, 30, 9);
        var free = Rect.at(68, 41, 30, 9);
        var body = new Request(Component.literal("Body"), Priority.BODY, -1, List.of(globe, crossesOrbit, free));
        var placed = OrbitMap3dLabels.place(VIEW, List.of(body), List.of(globe), crossesOrbit::overlaps);
        assertEquals(free, placed.getFirst().bounds());
    }

    @Test
    public void aSelectedNodeCanUseADiagonalWhenItsHandlesFillTheFourSides() {
        var anchor = Rect.at(45, 45, 7, 7);
        var positions = OrbitMap3dLabels.around(anchor, 15, 9);
        var handles = List.of(Rect.at(46, 60, 4, 4), Rect.at(60, 46, 4, 4),
                Rect.at(46, 30, 4, 4), Rect.at(35, 46, 4, 4));
        var node = new Request(Component.literal("Node"), Priority.NODE, -1, positions);
        var placed = OrbitMap3dLabels.place(VIEW, List.of(node), handles, rect -> false);
        assertEquals(Rect.at(57, 57, 15, 9), placed.getFirst().bounds());
    }
}
