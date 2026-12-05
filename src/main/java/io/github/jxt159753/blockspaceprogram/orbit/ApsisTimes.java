package io.github.jxt159753.blockspaceprogram.orbit;

/** Seconds until the next apsides of the forecast conic. Infinity denotes no future passage. */
public record ApsisTimes(double apoapsis, double periapsis) {
    public static ApsisTimes from(OrbitElements elements, double mu, double now) {
        double apoapsis = elements.eccentricity() < 1 ? elements.timeAtTrueAnomaly(mu, Math.PI, now) - now
                : Double.POSITIVE_INFINITY;
        double periapsis = elements.timeAtTrueAnomaly(mu, 0, now) - now;
        return new ApsisTimes(apoapsis, periapsis);
    }
}
