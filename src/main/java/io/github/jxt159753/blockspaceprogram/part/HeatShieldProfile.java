package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.part.RevolvedProfile.Ring;
import java.util.ArrayList;
import java.util.List;

/** A spherical cap, a tangent rounded lip and a straight skirt, in the marker's vertical metre. */
public final class HeatShieldProfile {
    private static final int CAP_SEGMENTS = 8;
    private static final int LIP_SEGMENTS = 5;

    private HeatShieldProfile() {}

    public static RevolvedProfile create(double diameter) {
        double radius = diameter * 0.5;
        double depth = Math.min(0.5, diameter * 0.12);
        double lip = Math.min(0.10, depth * 0.3);
        // The cap sphere and lip circle touch internally. The lip meets the skirt at y = depth.
        double sphere = (radius * radius + depth * depth - 2 * radius * lip) / (2 * (depth - lip));
        double angle = Math.atan2(radius - lip, sphere - depth);
        var rings = new ArrayList<Ring>();
        for (int i = 0; i <= CAP_SEGMENTS; i++) {
            double t = angle * i / CAP_SEGMENTS;
            double s = Math.sin(t * 0.5);
            rings.add(new Ring(2 * sphere * s * s, sphere * Math.sin(t)));
        }
        for (int i = 1; i < LIP_SEGMENTS; i++) {
            double t = angle + (Math.PI * 0.5 - angle) * i / LIP_SEGMENTS;
            rings.add(new Ring(depth - lip * Math.cos(t), radius - lip + lip * Math.sin(t)));
        }
        rings.add(new Ring(depth, radius));
        rings.add(new Ring(1, radius));
        return new RevolvedProfile(rings);
    }

    /** A compact visual substitute at the top of the marker when world fitting is disabled. */
    public static RevolvedProfile plate() {
        return new RevolvedProfile(List.of(new Ring(0.875, 0), new Ring(0.875, 0.46), new Ring(0.92, 0.5), new Ring(1, 0.5)));
    }

    /** Bound collision and projection work even for an extremely long, narrow support. */
    public static boolean fits(double diameter, int maxBlocks) {
        long side = (long) Math.ceil(diameter);
        return side > 0 && side <= maxBlocks && side * side <= maxBlocks;
    }

    static boolean valid(RevolvedProfile profile) {
        var first = profile.rings().getFirst();
        var last = profile.rings().getLast();
        return first.y() == 0 && first.radius() == 0 && last.y() == 1 && last.radius() >= 0.5
                && profile.radius() == last.radius() && fits(2 * last.radius(), Integer.MAX_VALUE);
    }
}
