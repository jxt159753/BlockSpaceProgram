package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.LandingReport;
import io.github.jxt159753.blockspaceprogram.assembly.OrbitalShipPropulsion;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.SolarPanelDeployment;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** Resolves an owned ship and its current representation on the server thread. */
public final class OrbitalFlightControl {
    private final MinecraftServer server;
    private final UUID shipId;
    private final UUID ownerId;

    public OrbitalFlightControl(MinecraftServer server, UUID shipId, UUID ownerId) {
        this.server = server;
        this.shipId = shipId;
        this.ownerId = ownerId;
    }

    @Nullable
    public Telemetry telemetry() {
        var data = OrbitalSavedData.get(server);
        var stored = onRails(data);
        if (stored != null) {
            var queued = stored.maneuver();
            var node = queued.or(() -> data.maneuverDraft(shipId));
            var orbital = orbitTelemetry(data.system(), stored.orbit(), storedSeconds(data), true, node, queued.isPresent());
            return new Telemetry(onRailsTelemetry(data, stored, orbital), orbital, null);
        }
        var ship = AssembledShipEntity.findOwnedFlight(server, shipId, ownerId);
        if (ship == null) {
            return null;
        }
        var orbit = ship.level().dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                ? OrbitalRegion.get(server).orbitFor(ship, data) : null;
        return new Telemetry(ship.flightControl().telemetry(),
                orbit == null ? null : orbitTelemetry(data.system(), orbit, data.orbitSeconds(), false, Optional.empty(), false),
                ship.landingReport());
    }

    @Nullable
    public ShipFlightControl.Power power() {
        var data = OrbitalSavedData.get(server);
        var stored = onRails(data);
        if (stored != null) {
            var snapshot = OrbitalShipPropulsion.read(server.registryAccess(), stored.shipData());
            return snapshot == null ? null : snapshot.power(data.powerDemand(shipId),
                    OrbitalSunlight.powerAt(data.system(), stored, snapshot, storedSeconds(data)));
        }
        var ship = AssembledShipEntity.findOwnedFlight(server, shipId, ownerId);
        return ship == null ? null : ship.flightControl().power();
    }

    public ManeuverResult addManeuverNode(ManeuverNode node) {
        var data = OrbitalSavedData.get(server);
        var ship = onRails(data);
        return ship == null ? ManeuverResult.MISSING_SHIP : data.planManeuver(ship, node, server.registryAccess());
    }

    public ManeuverResult deleteManeuverNode() {
        var data = OrbitalSavedData.get(server);
        return onRails(data) == null ? ManeuverResult.MISSING_SHIP
                : data.commandManeuver(shipId, Optional.empty(), server.registryAccess());
    }

    public ManeuverResult executeManeuverNode() {
        var data = OrbitalSavedData.get(server);
        var ship = onRails(data);
        return ship == null ? ManeuverResult.MISSING_SHIP : data.executeManeuver(ship, server.registryAccess());
    }

    public WarpResult warpTo(double seconds) {
        if (!OrbitalTimeWarp.isPrivateWorld(server)) {
            return WarpResult.MULTIPLAYER;
        }
        var owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null || !owner.isAlive() || !OrbitalTimeWarp.canUse(owner)) {
            return WarpResult.FORBIDDEN;
        }
        var space = ModList.get().isLoaded("sable") ? server.getLevel(BlockSpaceProgram.ORBITAL_SPACE) : null;
        if (space == null) {
            return WarpResult.NOT_IN_ORBIT;
        }
        var data = OrbitalSavedData.get(server);
        var region = OrbitalRegion.get(server);
        if (onRails(data) == null && !(region.reference() != null
                && space.getEntity(shipId) instanceof AssembledShipEntity ship
                && ownerId.equals(ship.owner()) && ship.flightControl() != null)) {
            return WarpResult.NOT_IN_ORBIT;
        }
        return data.timeWarp().warpTo(data, owner, seconds);
    }

    public boolean releaseOnRails(BooleanSupplier connection) {
        var data = OrbitalSavedData.get(server);
        var ship = onRails(data);
        var controls = data.handoffControls(shipId);
        return ship != null && controls != null && controls.releaseRemote(connection, ship.orientation());
    }

    @Nullable
    private OrbitingShip onRails(OrbitalSavedData data) {
        var ship = data.ship(shipId);
        return ship != null && ownerId.equals(ship.ownerId()) ? ship : null;
    }

    private double storedSeconds(OrbitalSavedData data) {
        var descent = data.pendingDescent(shipId);
        return descent == null ? data.orbitSeconds() : descent.seconds();
    }

    private static OrbitTelemetry orbitTelemetry(OrbitalSystem system, Orbit orbit, double seconds, boolean onRails,
            Optional<ManeuverNode> maneuver, boolean queued) {
        var body = system.body(orbit.center());
        var elements = orbit.elements();
        return new OrbitTelemetry(orbit, seconds, system.relativeState(orbit, seconds),
                elements.periapsis() - body.radius(), elements.apoapsis() - body.radius(),
                elements.period(body.gravitationalParameter()), onRails, maneuver, queued);
    }

    private ShipFlightControl.Telemetry onRailsTelemetry(OrbitalSavedData data, OrbitingShip ship, OrbitTelemetry orbital) {
        var body = data.system().body(ship.orbit().center());
        var state = orbital.state();
        double radius = state.position().length();
        var shipData = ship.shipData();
        var snapshot = OrbitalShipPropulsion.read(server.registryAccess(), shipData);
        var propulsion = snapshot == null ? null : snapshot.propulsion();
        var controls = data.handoffControls(shipId);
        var orientation = ship.orientation();
        if (controls != null) {
            controls.checkConnection(orientation);
        }
        var profile = PlanetFlightProperties.profile(body.id());
        return new ShipFlightControl.Telemetry(shipId, BlockSpaceProgram.ORBITAL_SPACE.location(), state.position(),
                state.velocity(), radius - body.radius(), ShipFlightControl.Attitude.fromOrientation(orientation),
                ship.angularVelocity(), propulsion == null ? 0 : propulsion.wetMass(),
                propulsion == null ? 0 : propulsion.fuel(), propulsion == null ? 0 : propulsion.electric(), 0,
                propulsion == null ? 0 : propulsion.netThrust(),
                body.gravitationalParameter() / (radius * radius), 0, 0, controls == null || controls.enginesOn(),
                snapshot == null ? -1 : snapshot.stage(),
                controls == null ? AttitudeMode.MANUAL : controls.attitudeMode(),
                controls == null ? ThrottleMode.MANUAL : controls.throttleMode(), Vec3.ZERO, false,
                profile == null ? null : profile.flight(), state.position().dot(state.velocity()) / radius, false, Vec3.ZERO,
                snapshot == null ? ShipFlightControl.LandingLegStatus.RETRACTED : snapshot.landingLegs(),
                snapshot == null ? SolarPanelDeployment.Status.RETRACTED : snapshot.solarPanelsStatus(),
                snapshot == null ? 0 : snapshot.brokenSolarPanels(), AssembledShipEntity.readGridFinsDeployed(shipData), "idle");
    }

    public record Telemetry(ShipFlightControl.Telemetry flight, @Nullable OrbitTelemetry orbit,
                            @Nullable LandingReport landing) {}

    /** A center-relative, inertial reading at the current shared orbital time. Apsides are altitudes in meters. */
    public record OrbitTelemetry(Orbit orbit, double seconds, OrbitalState state, double periapsis, double apoapsis,
                                 double period, boolean onRails, Optional<ManeuverNode> maneuver, boolean queued) {}

    public enum WarpResult {
        STARTED, MULTIPLAYER, FORBIDDEN, NOT_IN_ORBIT, UNSAFE_POSITION, NOT_COASTING, RECOVERY, INVALID_TIME, BUSY
    }
}
