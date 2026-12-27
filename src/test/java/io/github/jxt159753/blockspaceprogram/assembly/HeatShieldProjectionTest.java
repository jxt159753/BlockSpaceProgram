package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AeroProjection.Side;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldProfile;
import io.github.jxt159753.blockspaceprogram.part.ProfileProjection;
import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Point;
import java.util.function.UnaryOperator;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HeatShieldProjectionTest {
    @Test
    public void onlyTheOutwardViewCoversTheDeckCorners() {
        var hull = new Grid();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                hull.addBlock(x, 1, z, 1, 0, 1);
            }
        }
        var grid = new Grid();
        var profile = HeatShieldProfile.create(3);
        UnaryOperator<Point> transform = p -> new Point(p.x() + 1.5, p.y(), p.z() + 1.5);
        var consumer = shield(grid);
        ProfileProjection.rasterize(profile.mesh(0, 2 * Math.PI, false), transform, consumer);
        var disk = grid.summarize(2, hull);
        // Without the square rule, a circle leaves 1 - pi/4 (~21%) exposed, 32 of 144 quarter cells here.
        assertEquals(2, disk.exposedArea(Side.NEG_Y, 0), 0);
        ProfileProjection.shieldFace(profile.radius(), transform, consumer);
        var shielded = grid.summarize(2, hull);
        assertEquals(0, shielded.exposedArea(Side.NEG_Y, 0), 0);
        assertEquals(9, shielded.exposedArea(Side.NEG_Y, 1), 0);
        for (var side : Side.values()) {
            if (side != Side.NEG_Y) {
                assertEquals(disk.exposedArea(side, 0), shielded.exposedArea(side, 0), 0);
                assertEquals(disk.exposedArea(side, 1), shielded.exposedArea(side, 1), 0);
            }
        }
    }

    @Test
    public void footprintRotatesWithTheShieldAndAcceptsNegativeGridCoordinates() {
        var grid = new Grid();
        ProfileProjection.shieldFace(2, p -> new Point(1 - p.y(), p.x() - 2, p.z() - 2), shield(grid));
        var result = grid.summarize(2);
        for (var side : Side.values()) {
            assertEquals(side == Side.POS_X ? 16 : 0, result.exposedArea(side, 1), 0);
        }
    }

    private static ProfileProjection.FaceConsumer shield(Grid grid) {
        return (axis, positive, depth, u, v) -> grid.addFace(Side.of(axis, positive ? 1 : -1), depth, u, v, 1, 1, 1);
    }
}
