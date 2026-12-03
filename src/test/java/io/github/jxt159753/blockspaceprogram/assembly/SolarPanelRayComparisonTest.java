package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PartSolarPanel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SolarPanelRayComparisonTest {
    private static final PartSolarPanel.Performance PERFORMANCE = new PartSolarPanel.Performance(300, 3, 3, 2_000);
    private static final int DIRECTIONS = 1_000;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

    @Test
    public void compareTheThreeAcceptanceLayoutsAgainstPerPixelRays() {
        var deck = new ArrayList<ShipSolarPanel>();
        for (int i = 0; i < 5; i++) {
            deck.add(panel(i + 0.5, 2, 0.5, Direction.UP, Direction.SOUTH));
        }
        var hull = new AABB(0, 0, 0, 5, 2, 1);
        compare("Deck", deck, List.of(hull));
        compare("Half shaded deck", deck, List.of(hull, new AABB(0, 2, 0.5, 2.5, 5, 1.5)));
        compare("Column", List.of(
                        panel(4, 2.5, 1.5, Direction.EAST, Direction.UP),
                        panel(-1, 2.5, 1.5, Direction.WEST, Direction.SOUTH),
                        panel(1.5, 2.5, 4, Direction.SOUTH, Direction.UP),
                        panel(1.5, 2.5, -1, Direction.NORTH, Direction.EAST)),
                List.of(new AABB(0, 0, 0, 3, 5, 3), new AABB(3, 2, 1, 4, 3, 2),
                        new AABB(-1, 2, 1, 0, 3, 2), new AABB(1, 2, 3, 2, 3, 4), new AABB(1, 2, -1, 2, 3, 0)));
    }

    private static void compare(String name, List<ShipSolarPanel> panels, List<AABB> boxes) {
        var grid = new AeroProjection.Grid();
        for (var box : boxes) {
            grid.addBox((int) (box.minX * 4), (int) (box.minY * 4), (int) (box.minZ * 4),
                    (int) (box.getXsize() * 4), (int) (box.getYsize() * 4), (int) (box.getZsize() * 4), 0, 0);
        }
        var exposed = panels.stream().map(panel -> panel.exposure(grid)).toList();
        for (var side : Direction.values()) {
            var sun = Vec3.atLowerCornerOf(side.getNormal());
            assertEquals(name + " along " + side, rays(panels, boxes, sun), projected(panels, exposed, sun), 1e-8);
        }

        double absoluteError = 0;
        double totalReference = 0;
        double relativeError = 0;
        double maxRelative = 0;
        double maxWatts = 0;
        int litSamples = 0;
        for (int i = 0; i < DIRECTIONS; i++) {
            double y = 2 * (i + 0.5) / DIRECTIONS - 1;
            double radial = Math.sqrt(1 - y * y);
            var sun = new Vec3(radial * Math.cos(i * GOLDEN_ANGLE), y, radial * Math.sin(i * GOLDEN_ANGLE));
            double reference = rays(panels, boxes, sun);
            double error = Math.abs(projected(panels, exposed, sun) - reference);
            absoluteError += error;
            totalReference += reference;
            maxWatts = Math.max(maxWatts, error);
            if (reference > 0) {
                relativeError += error / reference;
                maxRelative = Math.max(maxRelative, error / reference);
                litSamples++;
            }
        }
        System.out.printf("%s: mean relative %.2f%%, max relative %.2f%%, total absolute %.2f%%, max %.2f W%n",
                name, 100 * relativeError / litSamples, 100 * maxRelative, 100 * absoluteError / totalReference, maxWatts);
    }

    private static double projected(List<ShipSolarPanel> panels, List<ShipSolarPanel.Exposure> exposed, Vec3 sun) {
        double output = 0;
        for (int i = 0; i < panels.size(); i++) {
            double dot = panels.get(i).normalVector().dot(sun);
            var face = exposed.get(i);
            output += PERFORMANCE.power() * Math.abs(dot) * (dot < 0 ? face.negative() : face.positive());
        }
        return output;
    }

    private static double rays(List<ShipSolarPanel> panels, List<AABB> boxes, Vec3 sun) {
        double output = 0;
        for (var panel : panels) {
            var f = panel.extension();
            var across = f.cross(panel.normalVector());
            int visible = 0;
            for (int length = 0; length < 12; length++) {
                for (int width = 0; width < 4; width++) {
                    var start = panel.root().add(f.scale((length + 0.5) / 4)).add(across.scale((width + 0.5) / 4 - 0.5));
                    var offset = start.add(sun.scale(1e-6));
                    var end = start.add(sun.scale(64));
                    if (boxes.stream().noneMatch(box -> box.contains(offset) || box.clip(offset, end).isPresent())) {
                        visible++;
                    }
                }
            }
            output += PERFORMANCE.power() * Math.abs(panel.normalVector().dot(sun)) * visible / 48;
        }
        return output;
    }

    private static ShipSolarPanel panel(double x, double y, double z, Direction facing, Direction normal) {
        return new ShipSolarPanel(0, 0, new Vec3(x, y, z), facing, normal, 1, PERFORMANCE);
    }
}
