package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitVector;
import java.util.function.DoubleFunction;

/** Translates forecast positions into the frame used to draw them. */
@FunctionalInterface
interface OrbitalMapTrackFrame {
    OrbitalMapTrackFrame ABSOLUTE = (position, seconds) -> position;

    OrbitVector positionAt(OrbitVector position, double seconds);

    static OrbitalMapTrackFrame anchored(boolean root, double from, double now, DoubleFunction<OrbitVector> center) {
        return root ? ABSOLUTE : relativeTo(center, center.apply(Math.max(from, now)));
    }

    static OrbitalMapTrackFrame relativeTo(DoubleFunction<OrbitVector> center, OrbitVector origin) {
        return (position, seconds) -> position.subtract(center.apply(seconds)).add(origin);
    }
}
