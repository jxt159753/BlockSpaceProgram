package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleFunction;
import java.util.function.IntFunction;
import net.minecraft.resources.ResourceLocation;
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
        var body = system.findBody(dimension.location());
        if (body == null) {
            return null;
        }
        var profile = PlanetFlightProperties.profile(dimension.location());
        double seaLevel = profile == null ? level.getSeaLevel() : profile.flight().seaLevel();
        return surfaceSun(system, body, seaLevel, WorldWrapping.in(level).fold(position), seconds);
    }

    static @Nullable Vec3 surfaceSun(OrbitalSystem system, CelestialBody body, double seaLevel, Vec3 position, double seconds) {
        var frame = surfaceFrame(system, body, seaLevel, position, seconds);
        var absolute = system.bodyState(body.id(), seconds).position().add(frame.relativePosition());
        return inShadow(system, absolute, seconds) ? null : localSun(frame);
    }

    static @Nullable Vec3 inertialSun(OrbitalSystem system, Vec3 position, double seconds) {
        return inShadow(system, position, seconds) ? null : SUN_DIRECTION;
    }

    static double averagePower(OrbitalSystem system, OrbitalShipPropulsion snapshot, OrbitingShip ship,
            double from, double to, DoubleFunction<OrbitalState> path) {
        return new Samples(system, from, to).averagePower(snapshot, ship, path);
    }

    static double powerAt(OrbitalSystem system, OrbitingShip ship, OrbitalShipPropulsion snapshot, double seconds) {
        if (!snapshot.hasSolarPower()) {
            return 0;
        }
        return snapshot.solarPower(inertialSun(system, system.absoluteState(ship.orbit(), seconds).position(), seconds),
                ship.orientation());
    }

    static boolean inShadow(OrbitalSystem system, Vec3 position, double seconds) {
        for (var body : system.bodies()) {
            var center = system.bodyState(body.id(), seconds).position();
            if (intersectsSphere(position.x - center.x, position.y - center.y, position.z - center.z, body.radius())) {
                return true;
            }
        }
        return false;
    }

    /** A ray along inertial +Y, with the observer measured from the center of the sphere. */
    static boolean intersectsSphere(double x, double y, double z, double radius) {
        double chordSquared = radius * radius - x * x - z * z;
        // A tangent or a ray starting on the near surface and pointing out never enters the sphere.
        return chordSquared > 0 && y < Math.sqrt(chordSquared) - 1e-7;
    }

    /** All charging ships in this tick share the celestial positions at these times. */
    static final class Samples {
        private final double[] times;
        private final double[] radii;
        private final double[] gravity;
        private final Vec3[][] centers;
        private final Map<ResourceLocation, Integer> bodyIndices = new HashMap<>();

        Samples(OrbitalSystem system, double from, double to) {
            var bodies = system.bodies().toArray(CelestialBody[]::new);
            int count = SolarPanelDeployment.sampleCount(from, to);
            times = new double[count];
            radii = new double[bodies.length];
            gravity = new double[bodies.length];
            centers = new Vec3[count][bodies.length];
            for (int body = 0; body < bodies.length; body++) {
                radii[body] = bodies[body].radius();
                gravity[body] = bodies[body].gravitationalParameter();
                bodyIndices.put(bodies[body].id(), body);
            }
            for (int i = 0; i < count; i++) {
                times[i] = SolarPanelDeployment.sampleTime(from, to, i, count);
                for (int body = 0; body < bodies.length; body++) {
                    centers[i][body] = system.bodyState(bodies[body].id(), times[i]).position();
                }
            }
        }

        double averagePower(OrbitalShipPropulsion snapshot, OrbitingShip ship) {
            var orbit = ship.orbit();
            int center = bodyIndices.get(orbit.center());
            var relative = orbit.elements().positionSampler(gravity[center]);
            return averagePowerAtSamples(snapshot, ship, i -> centers[i][center].add(relative.apply(times[i])));
        }

        double averagePower(OrbitalShipPropulsion snapshot, OrbitingShip ship, DoubleFunction<OrbitalState> path) {
            return averagePowerAtSamples(snapshot, ship, i -> path.apply(times[i]).position());
        }

        private double averagePowerAtSamples(OrbitalShipPropulsion snapshot, OrbitingShip ship, IntFunction<Vec3> position) {
            double unshaded = snapshot.solarPower(SUN_DIRECTION, ship.orientation());
            if (unshaded == 0 || times.length == 0) {
                return 0;
            }
            int lit = 0;
            for (int i = 0; i < times.length; i++) {
                if (!eclipsed(position.apply(i), centers[i])) {
                    lit++;
                }
            }
            return unshaded * (lit / (double) times.length);
        }

        private boolean eclipsed(Vec3 point, Vec3[] spheres) {
            for (int i = 0; i < radii.length; i++) {
                var center = spheres[i];
                if (intersectsSphere(point.x - center.x, point.y - center.y, point.z - center.z, radii[i])) {
                    return true;
                }
            }
            return false;
        }
    }
}
