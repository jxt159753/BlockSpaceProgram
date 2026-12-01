package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent.Stage;
import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneProgress;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

final class OrbitalMilestones {
    private OrbitalMilestones() {}

    static void inDimension(ServerLevel level, OrbitalSystem system, CelestialBody body, AssembledShipEntity ship,
            double seconds) {
        var profile = PlanetFlightProperties.profile(body.id());
        if (profile == null || !canReportOrbit(ship, body)) {
            return;
        }
        double threshold = threshold(profile);
        var motion = ship.activeFlight().motion();
        if (motion.center().y - profile.flight().seaLevel() > threshold) {
            var relative = FlightTrajectory.dimensionState(level, system, body, profile.flight().seaLevel(), motion, seconds);
            if (relative != null) {
                checkLive(ship, body, relative, seconds, threshold);
            }
        }
    }

    static void inRegion(OrbitalSystem system, AssembledShipEntity ship, OrbitalState absolute, double seconds) {
        var body = system.centerAt(absolute.position(), seconds);
        if (canReportOrbit(ship, body)) {
            double threshold = threshold(PlanetFlightProperties.profile(body.id()));
            var relative = absolute.subtract(system.bodyState(body.id(), seconds));
            checkLive(ship, body, relative, seconds, threshold);
        }
    }

    private static boolean canReportOrbit(AssembledShipEntity ship, CelestialBody body) {
        return !ship.isDebris() && !ship.isBenchmark() && !ship.milestones().hasOrbit(body.id());
    }

    private static void checkLive(AssembledShipEntity ship, CelestialBody body, OrbitalState relative, double seconds,
            double threshold) {
        if (relative.position().length() - body.radius() <= threshold) {
            return;
        }
        var elements = FlightTrajectory.fit(body, relative, seconds);
        if (elements == null) {
            return;
        }
        OrbitMilestone.detect(body.radius(), elements.periapsis(), elements.apoapsis(), threshold).ifPresent(milestone -> {
            ship.milestones().markOrbit(body.id());
            Component apoapsis = Double.isFinite(milestone.apoapsisAltitude())
                    ? Component.translatable("caption.blockspaceprogram.kilometers", kilometers(milestone.apoapsisAltitude()))
                    : Component.literal("∞");
            ShipMilestoneEvent.report(ship, Stage.ORBIT, body.id(),
                    Stage.ORBIT.captionWithDetails(kilometers(milestone.periapsisAltitude()), apoapsis));
        });
    }

    static void onStoredChange(OrbitalSavedData data, Set<UUID> changes) {
        for (UUID id : changes) {
            var ship = data.ship(id);
            if (ship == null) {
                continue;
            }
            var orbit = ship.orbit();
            var body = data.system().body(orbit.center());
            double threshold = threshold(PlanetFlightProperties.profile(body.id()));
            var elements = orbit.elements();
            if (OrbitMilestone.detect(body.radius(), elements.periapsis(), elements.apoapsis(), threshold).isEmpty()) {
                continue;
            }
            var tag = ship.shipData();
            var progress = ShipMilestoneProgress.read(tag);
            if (!progress.hasOrbit(body.id())) {
                progress.markOrbit(body.id());
                progress.write(tag);
                data.updateShipData(ship, tag);
                ShipMilestoneEvent.post(Stage.ORBIT, id, ship.ownerId(), body.id());
            }
        }
    }

    static void soiChanged(AssembledShipEntity ship, ResourceLocation center) {
        if (!ship.isDebris() && ship.milestones().enterSoi(center)) {
            var name = Component.translatableWithFallback("map.blockspaceprogram.body." + center.getPath(), center.toString());
            ShipMilestoneEvent.report(ship, Stage.SOI_ENTER, center, Stage.SOI_ENTER.caption(name));
        }
    }

    static void soiChanged(OrbitalSavedData data, ShipOrbitEvent event) {
        var ship = data.ship(event.shipId());
        if (ship != null) {
            var tag = ship.shipData();
            var progress = ShipMilestoneProgress.read(tag);
            if (progress.enterSoi(event.center())) {
                progress.write(tag);
                data.updateShipData(ship, tag);
                ShipMilestoneEvent.post(Stage.SOI_ENTER, ship.id(), ship.ownerId(), event.center());
            }
        }
    }

    private static double threshold(@Nullable PlanetFlightProperties.Profile profile) {
        if (profile == null) {
            return Double.POSITIVE_INFINITY;
        }
        return profile.flight().hasAtmosphere() ? profile.flight().atmosphereTop()
                : profile.handoff().map(PlanetFlightProperties.HandoffHeights::descent).orElse(Double.POSITIVE_INFINITY);
    }

    private static String kilometers(double meters) {
        return String.format(Locale.ROOT, "%.2f", meters / 1_000);
    }
}
