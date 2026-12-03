package io.github.jxt159753.blockspaceprogram.part;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Axis;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Cut;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Vertex;
import java.util.List;
import org.junit.Test;

public class FairingSkinCutTest {
    @Test
    public void bothSeamDirectionsDivideTheWallAndNoseWithoutAddingFaces() {
        var wall = new RevolvedProfile(List.of(new Ring(0, 2.5), new Ring(1, 1.5)));
        var nose = NoseConeProfile.OGIVE.tessellate(NoseConeProfile.control(3, 1.5));
        for (var profile : List.of(wall, nose)) {
            var mesh = profile.mesh(0, Math.TAU, false);
            for (var axis : List.of(Axis.X, Axis.Z)) {
                var positive = new Cut(axis, 0, true);
                var negative = new Cut(axis, 0, false);
                var upper = mesh.stream().map(positive::clip).toList();
                var lower = mesh.stream().map(negative::clip).toList();
                assertEquals(mesh.size() / 2, upper.stream().filter(face -> face.size() >= 3).count());
                assertEquals(mesh.size() / 2, lower.stream().filter(face -> face.size() >= 3).count());
                assertTrue(upper.stream().flatMap(List::stream)
                        .allMatch(vertex -> axis.coordinate(vertex.position()) >= -1.0e-9));
                assertTrue(lower.stream().flatMap(List::stream)
                        .allMatch(vertex -> axis.coordinate(vertex.position()) <= 1.0e-9));
            }
        }
    }

    @Test
    public void offsetCutSharesItsIntersectionVerticesBetweenBothPieces() {
        var wall = new RevolvedProfile(List.of(new Ring(0, 2.5), new Ring(1, 1.5)));
        var positive = new Cut(Axis.X, 0.5, true);
        var negative = new Cut(Axis.X, 0.5, false);
        var mesh = wall.mesh(0, Math.TAU, false);
        var first = seam(mesh.stream().map(positive::clip).toList());
        var second = seam(mesh.stream().map(negative::clip).toList());
        assertTrue(!first.isEmpty());
        assertEquals(first, second);
    }

    private static List<Vertex> seam(List<List<Vertex>> polygons) {
        return polygons.stream().flatMap(List::stream).filter(vertex -> Math.abs(vertex.position().x() - 0.5) < 1.0e-9)
                .distinct().toList();
    }
}
