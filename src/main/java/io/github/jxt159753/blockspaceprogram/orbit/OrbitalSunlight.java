package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The parallel light used by both the celestial rendering and flight. */
public final class OrbitalSunlight {
    public static final Vec3 SUN_DIRECTION = new Vec3(0, 1, 0);

    private OrbitalSunlight() {}

    public static PlanetFrame surfaceFrame(OrbitalSystem system, CelestialBody body, double seaLevel, Vec3 position, double seconds) {
        return PlanetFrame.atDimension(system, body, seaLevel,
                new Vec3(position.x, Math.max(position.y, seaLevel), position.z), seconds);
    }

    public static Vec3 localSun(PlanetFrame frame) {
        return frame.toDimensionDirection(SUN_DIRECTION);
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
        return inShadow(body, frame.relativePosition()) ? null : localSun(frame);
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
        return inShadow(system, orbit, seconds) ? 0 : snapshot.solarPower(SUN_DIRECTION, ship.orientation());
    }

    static boolean inShadow(OrbitalSystem system, Orbit orbit, double seconds) {
        var center = system.body(orbit.center());
        return inShadow(center, orbit.elements().positionAt(center.gravitationalParameter(), seconds));
    }

    static boolean inShadow(CelestialBody body, Vec3 relativePosition) {
        return intersectsSphere(relativePosition.x, relativePosition.y, relativePosition.z, body.radius());
    }

    /** A ray along inertial +Y, with the observer measured from the center of the sphere. */
    static boolean intersectsSphere(double x, double y, double z, double radius) {
        double chordSquared = radius * radius - x * x - z * z;
        // A tangent or a ray starting on the near surface and pointing out never enters the sphere.
        return chordSquared > 0 && y < Math.sqrt(chordSquared) - 1e-7;
    }
}
