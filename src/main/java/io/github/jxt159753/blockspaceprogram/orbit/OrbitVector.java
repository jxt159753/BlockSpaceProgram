package io.github.jxt159753.blockspaceprogram.orbit;

/** Immutable inertial vector used by the map's prediction and projection. */
public record OrbitVector(double x, double y, double z) {
    public static final OrbitVector ZERO = new OrbitVector(0, 0, 0);
    public static final OrbitVector NORTH = new OrbitVector(0, 0, 1);

    public OrbitVector add(OrbitVector other) {
        return new OrbitVector(x + other.x, y + other.y, z + other.z);
    }

    public OrbitVector subtract(OrbitVector other) {
        return new OrbitVector(x - other.x, y - other.y, z - other.z);
    }

    public OrbitVector scale(double factor) {
        return new OrbitVector(x * factor, y * factor, z * factor);
    }

    public double dot(OrbitVector other) {
        return x * other.x + y * other.y + z * other.z;
    }

    public OrbitVector cross(OrbitVector other) {
        return new OrbitVector(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x);
    }

    public double lengthSquared() {
        return dot(this);
    }

    public double length() {
        return Math.sqrt(lengthSquared());
    }

    public OrbitVector normalize() {
        return scale(1 / length());
    }

    public OrbitVector lerp(OrbitVector other, double fraction) {
        return new OrbitVector(x + (other.x - x) * fraction, y + (other.y - y) * fraction,
                z + (other.z - z) * fraction);
    }
}
