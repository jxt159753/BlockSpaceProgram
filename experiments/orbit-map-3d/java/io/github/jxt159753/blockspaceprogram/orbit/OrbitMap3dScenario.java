package io.github.jxt159753.blockspaceprogram.orbit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Repeatable scenes for the renderer, picking and transfer measurements. */
public final class OrbitMap3dScenario {
    public static final ResourceLocation OUTER = ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "outer_moon");
    public static final double PARKING_RADIUS = 69_000;
    private static final double BURN_TIME = 65;
    private static final double MOON_RADIUS = 590_000;
    // Offset from the intercept phase for a trailing-side flyby back toward the primary.
    private static final double FLYBY_PHASE = -0.24;

    private OrbitMap3dScenario() {}

    public static Scene transfer() {
        var legacy = OrbitalSystem.legacy();
        var home = legacy.body(OrbitalSystem.MOTHER_PLANET);
        var moonModel = legacy.body(OrbitalSystem.MOON);
        var parking = parking(PARKING_RADIUS, 0, 0, 0);
        double homeRate = 2 * Math.PI / parking.elements().period(home.gravitationalParameter());
        double lunarRate = Math.sqrt(home.gravitationalParameter() / MOON_RADIUS) / MOON_RADIUS;
        double transferAxis = (PARKING_RADIUS + MOON_RADIUS) / 2;
        double transferTime = OrbitalPlanner.hohmannTransferSeconds(transferAxis, home.gravitationalParameter());
        double moonAngle = Math.PI - lunarRate * transferTime + (homeRate - lunarRate) * BURN_TIME + FLYBY_PHASE;
        var moon = new CelestialBody(moonModel.id(), moonModel.radius(), moonModel.gravitationalParameter(),
                parking(MOON_RADIUS, 0, 0, moonAngle));
        var outer = new CelestialBody(OUTER, 19_000, 6.1e8, parking(1_120_000, 0.09, 0.2, -0.28));
        var system = new OrbitalSystem(home, moon, outer);
        double boost = Math.sqrt(home.gravitationalParameter() / PARKING_RADIUS)
                * (Math.sqrt(MOON_RADIUS / transferAxis) - 1);
        return new Scene(system, parking, List.of(new ManeuverNode(BURN_TIME, new Vec3(boost, 0, 0))), List.of());
    }

    public static Scene picking() {
        return new Scene(transfer().system(), parking(PARKING_RADIUS * 1.19, 0.28, 0.5, -2.14),
                List.of(new ManeuverNode(130, new Vec3(24, 5, -3))), List.of());
    }

    public static Scene load() {
        var flights = new ArrayList<Orbit>(19);
        for (int i = 0; i < 19; i++) {
            flights.add(parking(80_000 + 4_800 * i, 0.06 + 0.026 * i, 0.67 * i, 0.54 * i));
        }
        var burns = new ArrayList<ManeuverNode>(8);
        for (int i = 0; i < 8; i++) {
            burns.add(new ManeuverNode(130 + i * 150, new Vec3(13, 4 * Math.cos(i), 4 * Math.sin(i))));
        }
        return new Scene(transfer().system(), parking(97_000, 0.29, 0.55, 0.2), burns, flights);
    }

    private static Orbit parking(double radius, double inclination, double longitude, double anomaly) {
        return new Orbit(OrbitalSystem.MOTHER_PLANET,
                OrbitElements.fromSemiMajorAxis(radius, 0, inclination, longitude, 0, anomaly, 0));
    }

    public record Scene(OrbitalSystem system, Orbit ship, List<ManeuverNode> burns, List<Orbit> otherShips) {}
}
