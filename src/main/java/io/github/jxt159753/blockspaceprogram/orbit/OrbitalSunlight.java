package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Sampled in inertial coordinates, shared by celestial rendering and flight. */
public final class OrbitalSunlight {
    private static final Sample LEGACY = new Sample(new Vec3(0, 1, 0), 1, Math.sin(Math.toRadians(1.5)));

    private OrbitalSunlight() {}

    /** The relative radius is the sine of the apparent angular radius. */
    public record Sample(Vec3 direction, double intensity, double relativeRadius) {}

    public static Sample at(OrbitalSystem system, Vec3 position, double seconds) {
        var sun = system.sun();
        if (sun == null) {
            return LEGACY;
        }
        var ray = system.bodyState(sun.id(), seconds).position().subtract(position);
        double distance = ray.length();
        if (distance == 0) {
            return new Sample(Vec3.ZERO, 0, 1);
        }
        var home = system.findBody(OrbitalSystem.MOTHER_PLANET);
        double ratio = home == null || home.orbit() == null ? 1 : home.orbit().elements().semiMajorAxis() / distance;
        return new Sample(ray.scale(1 / distance), ratio * ratio, Math.min(1, sun.radius() / distance));
    }

    public static PlanetFrame surfaceFrame(OrbitalSystem system, CelestialBody body, double seaLevel, Vec3 position, double seconds) {
        return PlanetFrame.atDimension(system, body, seaLevel,
                new Vec3(position.x, Math.max(position.y, seaLevel), position.z), seconds);
    }

    static @Nullable Vec3 forFlight(AssembledShipEntity ship, Vec3 position, double seconds) {
        if (!(ship.level() instanceof ServerLevel level)) {
            return null;
        }
        var server = level.getServer();
        var system = OrbitalSavedData.get(server).system();
        var dimension = level.dimension();
        if (dimension.equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            return OrbitalRegion.get(server).solarDirection(ship, system, position, seconds);
        }
        var body = system.bodyInDimension(dimension.location());
        if (body == null) {
            return null;
        }
        var profile = PlanetFlightProperties.profile(dimension.location());
        double seaLevel = profile == null ? level.getSeaLevel() : profile.flight().seaLevel();
        return surfaceSun(system, body, seaLevel, WorldWrapping.in(level).fold(position), seconds);
    }

    static @Nullable Vec3 surfaceSun(OrbitalSystem system, CelestialBody body, double seaLevel, Vec3 position, double seconds) {
        var frame = surfaceFrame(system, body, seaLevel, position, seconds);
        var light = flux(system, body, frame.relativePosition(), seconds);
        return light == null ? null : frame.toDimensionDirection(light);
    }

    static double powerAt(OrbitalSystem system, OrbitingShip ship, OrbitalShipPropulsion snapshot, double seconds) {
        return snapshot.hasSolarPower() ? powerAt(system, ship.orbit(), ship, snapshot, seconds) : 0;
    }

    /** Use the forecast coast position at the end of the step to supply the burn for that step. */
    static double maneuverPower(OrbitalSystem system, OrbitingShip ship, OrbitalShipPropulsion snapshot, double from, double to) {
        if (!snapshot.hasSolarPower()) {
            return 0;
        }
        return powerAt(system, system.advance(ship.orbit(), from, to), ship, snapshot, to);
    }

    private static double powerAt(OrbitalSystem system, Orbit orbit, OrbitingShip ship, OrbitalShipPropulsion snapshot, double seconds) {
        var center = system.body(orbit.center());
        var relative = orbit.elements().positionAt(center.gravitationalParameter(), seconds);
        return snapshot.solarPower(flux(system, center, relative, seconds), ship.orientation());
    }

    /** Panel power is linear in the light vector. Its magnitude carries the inverse-square factor. */
    static @Nullable Vec3 flux(OrbitalSystem system, CelestialBody center, Vec3 relative, double seconds) {
        var position = system.bodyState(center.id(), seconds).position().add(relative);
        var sample = at(system, position, seconds);
        if (center.star() == null && intersectsSphere(relative, sample.direction(), center.radius())) {
            return null;
        }
        return sample.direction().scale(sample.intensity());
    }

    /** A unit ray toward the star, with the observer measured from the occluding body's center. */
    static boolean intersectsSphere(Vec3 relative, Vec3 direction, double radius) {
        double chordSquared = radius * radius - relative.cross(direction).lengthSqr();
        // A tangent or a ray starting on the near surface and pointing out never enters the sphere.
        return chordSquared > 0 && relative.dot(direction) < Math.sqrt(chordSquared) - 1e-7;
    }
}
