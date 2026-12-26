package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ComputerFixture;
import io.github.jxt159753.blockspaceprogram.assembly.ComputerFlight;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.EnumSet;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Two real rigid bodies in a common 10 km local region. The target's port points along local +Y. */
public final class DockingExperiment {
    private final ServerPlayer pilot;
    private final AssembledShipEntity chaser;
    private final AssembledShipEntity target;
    private final ShipDocking.PortPair pair;
    private final double radius;
    private final double initialFuel;
    private final int nodes;
    private String phase = "waiting";
    private Vec3 desired = Vec3.ZERO;
    private Vec3 relative;
    private Vec3 velocity;
    private ShipDocking.Approach approach;
    private boolean aligned;
    private boolean capturing;
    private int samples;
    private int captured = -1;

    public DockingExperiment(ServerPlayer pilot, AssembledShipEntity launch, String profile) {
        this.pilot = pilot;
        Vec3 side = switch (profile) {
            case "front" -> new Vec3(0, 1, 0);
            case "side" -> new Vec3(1, 0, 0);
            case "rear" -> new Vec3(0, -1, 0);
            default -> throw new IllegalArgumentException(profile);
        };
        var server = pilot.getServer();
        var passive = ComputerFixture.target(server.overworld());
        var data = OrbitalSavedData.get(server);
        var body = data.system().body(Level.OVERWORLD.location());
        var region = OrbitalRegion.get(server);
        double r = body.radius() + 10_000;
        var position = new Vec3(r, 0, 0);
        var speed = new Vec3(0, Math.sqrt(body.gravitationalParameter() / r), 0);
        var direction = OrbitalRegion.toInertial(side);
        chaser = insert(launch, position.add(direction.scale(200)), speed.subtract(direction.scale(5)),
                new Quaterniond().rotateZ(Math.toRadians(8)));
        target = insert(passive, position, speed, new Quaterniond());
        if (!region.samePhysicsRegion(chaser, target)) throw new IllegalStateException("Different physics regions");
        if (target.flightControl().claimRemote(() -> !target.isRemoved()) != ShipFlightControl.RemoteResult.CONNECTED) {
            throw new IllegalStateException("No loading ticket for target");
        }
        var jets = EnumSet.noneOf(Direction.class);
        chaser.design().nodes().forEach(node -> node.rcs().forEach(jet -> jets.add(jet.outlet().exhaust())));
        if (jets.size() != 6) throw new IllegalStateException("Missing translation axis");
        var own = chaser.activeFlight().dockingCraft();
        var other = target.activeFlight().dockingCraft();
        if (Math.toDegrees(other.angularVelocity().length()) > 0.5) throw new IllegalStateException("Target rotating");
        var selected = ShipDocking.approach(own, other, WorldWrapping.XAxis.NONE, null);
        if (selected == null) throw new IllegalStateException("No matching pair");
        pair = selected.pair();
        radius = chaser.activeFlight().handoffRadius() + target.activeFlight().handoffRadius() + 5;
        initialFuel = chaser.propellant().fuel();
        nodes = chaser.design().nodes().size() + target.design().nodes().size();
        chaser.flightControl().setRcs(true);
        chaser.flightControl().setAttitudeMode(ShipFlightControl.AttitudeMode.HOLD);
    }

    private static AssembledShipEntity insert(AssembledShipEntity ship, Vec3 position, Vec3 velocity, Quaterniond attitude) {
        var server = ship.getServer();
        var data = OrbitalSavedData.get(server);
        var body = data.system().body(Level.OVERWORLD.location());
        var orbit = ShipOrbitHandoff.fit(body, new OrbitalState(position, velocity), data.orbitSeconds());
        var motion = new SableShipFlight.Motion(position, velocity, attitude, Vec3.ZERO);
        if (!OrbitalRegion.get(server).enter(data, ship, orbit, motion, OrbitalRegion.toInertialRotation())) {
            throw new IllegalStateException("Could not enter orbit");
        }
        ServerLevel space = server.getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        return (AssembledShipEntity) space.getEntity(ship.getUUID());
    }

    public AssembledShipEntity ship() {
        return chaser;
    }

    public AssembledShipEntity target() {
        return target;
    }

    public String phase() {
        return phase;
    }

    public double fuelUsed() {
        return initialFuel - chaser.propellant().fuel();
    }

    public double clearance() {
        var reading = approach.reading();
        return Math.sqrt(reading.lateralU() * reading.lateralU() + reading.lateralV() * reading.lateralV()
                + reading.axial() * reading.axial());
    }

    public boolean merged() {
        return target.isRemoved() && chaser.design().nodes().size() == nodes && chaser.dockingPorts().isEmpty();
    }

    public Map<String, Object> telemetry() {
        if (approach == null) return Map.of();
        var reading = approach.reading();
        return Map.of("x", relative.x, "y", relative.y, "z", relative.z, "speed", velocity.length(),
                "angle", reading.angleDegrees(), "closing", reading.closing(), "axial", reading.axial(),
                "lateral", Math.hypot(reading.lateralU(), reading.lateralV()), "radius", radius, "capture", capturing);
    }

    /** Lua supplies a velocity in the target frame. Only this loop commands RCS. */
    public void command(String phase, double x, double y, double z) {
        if (capturing) return;
        this.phase = phase;
        desired = new Vec3(x, y, z);
    }

    public void step(StringBuilder trace, int tick) {
        var own = chaser.activeFlight().dockingCraft();
        var other = target.activeFlight().dockingCraft();
        var flight = chaser.flightControl();
        approach = ShipDocking.approach(own, other, WorldWrapping.XAxis.NONE, pair);
        relative = own.center().subtract(other.center());
        velocity = own.velocity().subtract(other.velocity());
        if (chaser.isSoftCapturing()) {
            if (!capturing) captured = samples;
            capturing = true;
            phase = "capture";
        }
        if (capturing) {
            flight.setTranslation(0, 0, 0);
            if (samples - captured > 60) throw new IllegalStateException("Soft capture timed out");
        } else {
            if (!aligned && phase.equals("align")) {
                ComputerFlight.align(chaser, pilot, target, pair);
                aligned = true;
            }
            if (chaser.propellant().fuel() <= 0 || chaser.propellant().electric() <= 0) {
                throw new IllegalStateException("Out of fuel or electric power");
            }
            var error = desired.subtract(velocity);
            var control = new Quaterniond(own.orientation()).mul(chaser.pilotToShipRotation());
            var local = control.transformInverse(new Vector3d(error.x, error.y, error.z));
            // Direct CC translation is normalized by the allocator. Avoid alternating opposite pulses.
            if (!phase.equals("waiting") && local.length() > 0.075) local.normalize();
            else local.zero();
            flight.setTranslation(local.x, local.y, local.z);
        }
        var reading = approach.reading();
        trace.append(tick).append(',').append(samples++).append(',').append(phase).append(',')
                .append(relative.x).append(',').append(relative.y).append(',').append(relative.z).append(',')
                .append(relative.length()).append(',').append(velocity.length()).append(',').append(clearance()).append(',')
                .append(reading.angleDegrees()).append(',').append(reading.closing()).append(',').append(reading.axial())
                .append(',').append(Math.hypot(reading.lateralU(), reading.lateralV())).append(',').append(radius)
                .append(',').append(fuelUsed()).append('\n');
    }
}
