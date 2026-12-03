package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Tank;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleBinaryOperator;

public final class FairingShapeProfile {
    public static final double CLEARANCE = 0.25;
    private static final double MAX_ANGLE = Math.toRadians(20);
    private static final double HALF_SECTOR = Math.PI / RevolvedProfile.SECTORS;
    private static final int FLARE_SEGMENTS = 12;

    private FairingShapeProfile() {}

    public static double deckRadius(List<Cell> layer, double axisX, double axisZ) {
        int minX = layer.stream().mapToInt(Cell::x).min().orElseThrow();
        int maxX = layer.stream().mapToInt(Cell::x).max().orElseThrow();
        int minZ = layer.stream().mapToInt(Cell::z).min().orElseThrow();
        int maxZ = layer.stream().mapToInt(Cell::z).max().orElseThrow();
        int width = maxX - minX + 1;
        if (width == maxZ - minZ + 1 && layer.size() == (long) width * width
                && minX + width / 2.0 == axisX && minZ + width / 2.0 == axisZ) {
            return width / 2.0;
        }
        return layer.stream().mapToDouble(cell -> Math.hypot(
                Math.max(Math.abs(cell.x() - axisX), Math.abs(cell.x() + 1 - axisX)),
                Math.max(Math.abs(cell.z() - axisZ), Math.abs(cell.z() + 1 - axisZ)))).max().orElseThrow();
    }

    /**
     * Fit all 48 facets around the payload plus clearance. The support function returns the
     * farthest payload corner projected onto each facet's outward unit normal.
     */
    public static double payloadRadius(DoubleBinaryOperator support) {
        double apothem = 0;
        for (int i = 0; i < RevolvedProfile.SECTORS; i++) {
            double angle = (2 * i + 1) * HALF_SECTOR;
            apothem = Math.max(apothem, support.applyAsDouble(Math.cos(angle), Math.sin(angle)) + CLEARANCE);
        }
        return apothem / Math.cos(HALF_SECTOR);
    }

    public static Envelope fit(double deck, double base, double requiredRadius, double payloadHeight,
            NoseConeProfile style, double lengthRatio, double drag) {
        double radius = Math.max(base, requiredRadius);
        // The maximum derivative of 3t² - 2t³ is 1.5. Both endpoints have zero slope.
        double rise = 1.5 * (radius - base) / Math.tan(MAX_ANGLE);
        double floor = rise == 0 ? 0 : Math.ceil((rise + CLEARANCE) * 4) / 4;
        return new Envelope(deck, base, radius, rise, floor, floor + payloadHeight + CLEARANCE,
                style, lengthRatio, drag);
    }

    public static RevolvedProfile withNose(RevolvedProfile body, NoseConeProfile style, double lengthRatio) {
        var rings = new ArrayList<>(body.rings());
        var top = rings.getLast();
        var nose = style.tessellate(NoseConeProfile.control(2 * top.radius(), lengthRatio));
        for (var ring : nose.rings().subList(1, nose.rings().size())) {
            rings.add(new Ring(top.y() + ring.y(), ring.radius()));
        }
        return new RevolvedProfile(rings);
    }

    public static RevolvedProfile withOriginalNose(RevolvedProfile body) {
        var rings = new ArrayList<>(body.rings());
        var shoulder = rings.getLast();
        double radius = shoulder.radius();
        double length = 1.5 * radius;
        for (int i = 1; i < 16; i++) {
            double angle = i * (Math.PI / 2) / 16;
            rings.add(new Ring(shoulder.y() + length * Math.sin(angle), radius * Math.cos(angle)));
        }
        rings.add(new Ring(shoulder.y() + length, 0));
        return new RevolvedProfile(rings);
    }

    /**
     * Accept a solid square or exactly its perimeter. Feed a filled outline to the tank
     * algorithm for shape recognition and taper placement, then draw the profile as a wall.
     */
    public static List<Shell> panelColumns(Set<Cell> panels) {
        var layers = new HashMap<Integer, List<Cell>>();
        for (var cell : panels) {
            layers.computeIfAbsent(cell.y(), ignored -> new ArrayList<>()).add(cell);
        }
        var filled = new HashMap<Cell, Tank>();
        for (var layer : layers.values()) {
            fillOutline(layer, panels, filled);
        }
        var layout = SmoothTankLayout.find(filled);
        if (!layout.problems().isEmpty()) {
            throw new IllegalArgumentException("Panel layers must share an axis where they touch");
        }
        return layout.shells();
    }

    private static void fillOutline(List<Cell> layer, Set<Cell> panels, Map<Cell, Tank> filled) {
        int minX = layer.stream().mapToInt(Cell::x).min().orElseThrow();
        int maxX = layer.stream().mapToInt(Cell::x).max().orElseThrow();
        int minZ = layer.stream().mapToInt(Cell::z).min().orElseThrow();
        int maxZ = layer.stream().mapToInt(Cell::z).max().orElseThrow();
        int size = maxX - minX + 1;
        if (size != maxZ - minZ + 1) {
            throw new IllegalArgumentException("Panel layer must be square");
        }
        boolean solid = layer.size() == (long) size * size;
        if (!solid && layer.size() != 4L * (size - 1)) {
            throw new IllegalArgumentException("Panel layer must be solid or hollow");
        }
        int y = layer.getFirst().y();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                var cell = new Cell(x, y, z);
                boolean edge = x == minX || x == maxX || z == minZ || z == maxZ;
                if (edge && !panels.contains(cell)) {
                    throw new IllegalArgumentException("Panel outline has a gap");
                }
                filled.put(cell, new Tank(0, true));
            }
        }
    }

    public record Envelope(double deck, double base, double radius, double rise, double floor,
                           double shoulder, NoseConeProfile style, double lengthRatio, double drag) {
        public RevolvedProfile profile() {
            return withNose(body(), style, lengthRatio);
        }

        public RevolvedProfile originalNose() {
            return withOriginalNose(body());
        }

        private RevolvedProfile body() {
            var rings = new ArrayList<Ring>();
            if (deck < 0) {
                rings.add(new Ring(deck, base));
            }
            rings.add(new Ring(0, base));
            for (int i = 1; rise > 0 && i <= FLARE_SEGMENTS; i++) {
                double t = (double) i / FLARE_SEGMENTS;
                rings.add(new Ring(t * rise, base + (radius - base) * t * t * (3 - 2 * t)));
            }
            rings.add(new Ring(shoulder, radius));
            return new RevolvedProfile(rings);
        }
    }
}
