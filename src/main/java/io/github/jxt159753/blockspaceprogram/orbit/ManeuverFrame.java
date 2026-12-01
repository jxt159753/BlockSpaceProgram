package io.github.jxt159753.blockspaceprogram.orbit;

/** The maneuver axes in the inertial frame of the conic immediately before ignition. */
public record ManeuverFrame(OrbitVector prograde, OrbitVector normal, OrbitVector radialOut) {
    public static ManeuverFrame from(OrbitVector position, OrbitVector velocity) {
        var prograde = velocity.normalize();
        var normal = position.cross(velocity).normalize();
        return new ManeuverFrame(prograde, normal, prograde.cross(normal));
    }

    public OrbitVector toInertial(OrbitVector deltaV) {
        return prograde.scale(deltaV.x()).add(normal.scale(deltaV.y())).add(radialOut.scale(deltaV.z()));
    }
}
