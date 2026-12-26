package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.Telemetry;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Local horizon and osculating state of the test vehicle on either side of the handoff. */
public record ComputerOrbit(OrbitalMapOrbits track, OrbitalState state, Quaterniond frame,
                            double seconds, boolean space, double latitude, double altitude, double pitch) {
    public static ComputerOrbit read(AssembledShipEntity ship, Telemetry telemetry) {
        var data = OrbitalSavedData.get(ship.getServer());
        var system = data.system();
        var body = system.body(Level.OVERWORLD.location());
        double now = data.orbitSeconds();
        boolean space = ship.level().dimension() == BlockSpaceProgram.ORBITAL_SPACE;
        OrbitalState state;
        Quaterniond basis;
        if (space) {
            var absolute = OrbitalRegion.get(ship.getServer()).absoluteShipState(ship, data);
            if (absolute == null) throw new IllegalStateException("No local orbit");
            state = absolute.subtract(system.bodyState(body.id(), now));
            var frame = PlanetFrame.atOrbit(system, body, 0, state.position(), now);
            basis = OrbitalRegion.toInertialRotation().invert().mul(frame.dimensionToInertialRotation());
        } else {
            var frame = PlanetFrame.atDimension(system, body, telemetry.planet().seaLevel(), telemetry.position(), now);
            state = frame.toOrbit(telemetry.velocity());
            basis = new Quaterniond();
        }
        double radius = state.position().length();
        double latitude = Math.toDegrees(Math.asin(state.position().z / radius));
        var nose = ship.activeFlight().motion().orientation().transformPositiveY(new Vector3d());
        double pitch = Math.toDegrees(Math.asin(Math.clamp(basis.transformPositiveY(new Vector3d()).dot(nose), -1, 1)));
        var orbit = ShipOrbitHandoff.fit(body, state, now);
        return new ComputerOrbit(new OrbitalMapOrbits(system, orbit), state, basis, now, space,
                latitude, radius - body.radius(), pitch);
    }

    public double apoapsis() {
        return track.apoapsis() - track.surfaceRadius();
    }

    public double periapsis() {
        return track.periapsis() - track.surfaceRadius();
    }

    public double inclination() {
        return Math.toDegrees(track.orbit().elements().inclination());
    }

    public record Circularization(double seconds, Vector3d velocityChange) {}

    public double timeToApoapsis() {
        return ApsisTimes.from(track.orbit().elements(), track.body().gravitationalParameter(), seconds).apoapsis();
    }

    public Circularization circularize() {
        double mu = track.body().gravitationalParameter();
        double node = seconds + timeToApoapsis();
        var plan = OrbitalPlanner.circularize(track, node, mu, track.system().sphereOfInfluence(track.center()));
        if (plan.burn() == null) throw new IllegalStateException("Cannot circularize: " + plan.failure());
        var motion = track.relative(node);
        var axis = ManeuverFrame.from(motion.position(), motion.velocity());
        Vec3 local = OrbitalRegion.toLocal(OrbitalMapOrbits.minecraftVector(axis.toInertial(plan.burn().deltaV())));
        return new Circularization(node, new Vector3d(local.x, local.y, local.z));
    }
}
