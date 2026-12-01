package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.Optional;

record OrbitMilestone(double periapsisAltitude, double apoapsisAltitude) {
    static Optional<OrbitMilestone> detect(double bodyRadius, double periapsis, double apoapsis, double threshold) {
        double altitude = periapsis - bodyRadius;
        return altitude > threshold && Double.isFinite(apoapsis)
                ? Optional.of(new OrbitMilestone(altitude, apoapsis - bodyRadius)) : Optional.empty();
    }
}
