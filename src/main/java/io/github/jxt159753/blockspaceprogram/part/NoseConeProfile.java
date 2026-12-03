package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayList;
import java.util.List;

/** The four nose silhouettes, sampled with 16 intervals. Style overrides scale the height. */
public enum NoseConeProfile {
    OGIVE(1.5, 0.30),
    CONE(1.0, 0.40),
    BLUNT(0.7307, 0.50),
    DOME(0.6, 0.60);

    private static final int SEGMENTS = 16;
    private static final int TIP_SEGMENTS = 4;
    private final double lengthRatio;
    private final double dragCoefficient;

    NoseConeProfile(double lengthRatio, double dragCoefficient) {
        this.lengthRatio = lengthRatio;
        this.dragCoefficient = dragCoefficient;
    }

    public double lengthRatio() {
        return lengthRatio;
    }

    public double dragCoefficient() {
        return dragCoefficient;
    }

    public RevolvedProfile tessellate(RevolvedProfile control) {
        var rings = new ArrayList<Ring>(SEGMENTS + 1);
        rings.add(control.rings().getFirst());
        appendNose(rings, control.rings().getLast());
        return new RevolvedProfile(rings);
    }

    void appendNose(List<Ring> rings, Ring tip) {
        var shoulder = rings.getLast();
        double height = tip.y() - shoulder.y();
        for (int i = 1; i < SEGMENTS; i++) {
            Ring unit = unitRing(i);
            rings.add(new Ring(shoulder.y() + unit.y() * height, unit.radius() * shoulder.radius()));
        }
        rings.add(tip);
    }

    public static RevolvedProfile control(double diameter, double lengthRatio) {
        return new RevolvedProfile(List.of(new Ring(0, diameter / 2), new Ring(diameter * lengthRatio, 0)));
    }

    /** Fractional cap start, measured radially for the dome's crown. */
    public double accentStart() {
        return switch (this) {
            case OGIVE -> 0.9;
            case CONE -> 0.4;
            case BLUNT -> {
                var tip = bluntTip();
                yield tip.joinHeight() / tip.height();
            }
            case DOME -> Math.sqrt(1 - 0.15 * 0.15);
        };
    }

    private Ring unitRing(int index) {
        double t = (double) index / SEGMENTS;
        return switch (this) {
            case OGIVE -> {
                double length = lengthRatio * 2;
                double rho = (1 + length * length) / 2;
                double y = t * length;
                yield new Ring(t, Math.sqrt(rho * rho - y * y) + 1 - rho);
            }
            case CONE -> roundedRing(coneTip(), index);
            case BLUNT -> roundedRing(bluntTip(), index);
            case DOME -> {
                double angle = t * Math.PI / 2;
                yield new Ring(Math.sin(angle), Math.cos(angle));
            }
        };
    }

    private static Ring roundedRing(RoundedTip tip, int index) {
        int baseSegments = SEGMENTS - TIP_SEGMENTS;
        if (index <= baseSegments) {
            double y = tip.joinHeight() * index / baseSegments;
            return new Ring(y / tip.height(), 1 - tip.slope() * y);
        }
        double join = Math.atan(tip.slope());
        double angle = join + (Math.PI / 2 - join) * (index - baseSegments) / TIP_SEGMENTS;
        return new Ring((tip.center() + tip.radius() * Math.sin(angle)) / tip.height(), tip.radius() * Math.cos(angle));
    }

    private static RoundedTip coneTip() {
        double radius = 0.10;
        double center = 2 - radius;
        // Distance from the sphere centre to the line r = 1 - slope * y is the sphere radius.
        double slope = (center - radius * Math.sqrt(center * center + 1 - radius * radius))
                / (center * center - radius * radius);
        return new RoundedTip(radius, center, slope);
    }

    private static RoundedTip bluntTip() {
        double radius = 0.5;
        double angle = Math.toRadians(25);
        double slope = Math.tan(angle);
        return new RoundedTip(radius, (1 - radius / Math.cos(angle)) / slope, slope);
    }

    private record RoundedTip(double radius, double center, double slope) {
        double joinHeight() {
            return center + radius * slope / Math.hypot(1, slope);
        }

        double height() {
            return center + radius;
        }
    }
}
