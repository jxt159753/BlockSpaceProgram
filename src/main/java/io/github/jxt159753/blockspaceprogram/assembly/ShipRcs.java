package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Ship-local RCS mounts, shared by Sable flight and the assembly table. */
public final class ShipRcs {
    private ShipRcs() {}

    record Thruster(int index, int part, int group, Vector3dc point, Vector3dc direction, Vector3dc moment,
                    double thrust, double fuelFlow, double electricPower) {
        RcsAllocator.Jet jet(Vector3dc center) {
            return jet(center, 1);
        }

        RcsAllocator.Jet jet(Vector3dc center, double opening) {
            return new RcsAllocator.Jet(point.sub(center, new Vector3d()), direction, thrust * opening, fuelFlow * opening);
        }

        boolean supplied(double[] groupFuel, boolean powered) {
            return groupFuel[group] > 0 && (powered || electricPower == 0);
        }
    }

    record Firing(Thruster thruster, double opening) {
        double electricDraw() {
            return thruster.electricPower() * opening;
        }

        double actualOpening(double deviceScale) {
            return thruster.electricPower() > 0 ? opening * deviceScale : opening;
        }
    }

    record Command(List<Firing> firings, Vector3dc wheelTorque, List<RcsAllocator.Deflection> deflections) {
        static final Command IDLE = new Command(List.of(), new Vector3d(), List.of());
    }

    record Translation(List<RcsAllocator.Jet> jets, double wheelLimit, double mass) {
        boolean available() {
            return mass > 0 && !jets.isEmpty();
        }

        double acceleration(Vector3dc unit, boolean pure) {
            return available() ? RcsAllocator.translationThrust(jets, unit, wheelLimit, pure) / mass : 0;
        }
    }

    static Translation translationAuthority(List<Thruster> supplied, Vector3dc center, double mass, double wheelTorque,
            double wheelPower, double charge, double generation, double control) {
        double draw = wheelPower + supplied.stream().mapToDouble(Thruster::electricPower).sum();
        double scale = ElectricalPower.allocate(charge, generation, control, draw).deviceScale();
        var jets = supplied.stream().map(thruster -> thruster.jet(center, thruster.electricPower() > 0 ? scale : 1))
                .filter(jet -> jet.thrust() > 0).toList();
        return new Translation(jets, wheelPower > 0 ? wheelTorque * scale : wheelTorque, mass);
    }

    /** Estimate an upcoming node from synced fuel and pose while the server tracks a different node. */
    public static ManeuverThrottle.Plan estimateManeuver(AssembledShipEntity ship, @Nullable FuelTransfer.Reading reading,
            Vector3dc center, Vector3dc unit, double nodeDeltaV, double generation) {
        var design = ship.design();
        if (!ship.rcsEnabled() || design == null) {
            return ManeuverThrottle.Plan.MAIN_ENGINE;
        }
        var damage = ship.damagedParts();
        var groups = StagePerformance.tankGroups(design);
        var fuel = new double[groups.length];
        double wheelTorque = 0;
        double wheelPower = 0;
        for (int node = 0; node < groups.length; node++) {
            if (!damage.get(node)) {
                var part = design.nodes().get(node);
                fuel[groups[node]] += StagePerformance.fuelCapacity(part);
                wheelTorque += part.wheelTorque(ShipServerConfig.COMMAND_POD_WHEEL_TORQUE.get());
                wheelPower += part.wheelPower(ShipServerConfig.COMMAND_POD_WHEEL_POWER.get());
            }
        }
        if (!OrbitalShipPropulsion.readFuelGroups(fuel, reading)) {
            double capacity = Arrays.stream(fuel).sum();
            double fill = capacity > 0 ? Math.clamp(ship.fuel() / capacity, 0, 1) : 0;
            Arrays.setAll(fuel, group -> fuel[group] * fill);
        }
        double charge = ship.electric();
        var supplied = mounts(design, groups).stream()
                .filter(jet -> !damage.get(jet.part()) && jet.supplied(fuel, charge > 0 || generation > 0)).toList();
        var authority = translationAuthority(supplied, center, ship.dockingMass(), wheelTorque, wheelPower, charge, generation, 0);
        double maxSeconds = ShipServerConfig.MANEUVER_RCS_MAX_SECONDS.get();
        return ManeuverThrottle.plan(nodeDeltaV, maxSeconds > 0 ? authority.acceleration(unit, true) : 0, maxSeconds, authority.available());
    }

    static Command allocate(List<Firing> limits, Vector3dc center, Vector3dc translation, Vector3dc torque,
            double wheelLimit, double deviceScale) {
        return allocate(limits, center, translation, torque, wheelLimit, deviceScale, List.of());
    }

    static Command allocate(List<Firing> limits, Vector3dc center, Vector3dc translation, Vector3dc torque,
            double wheelLimit, double deviceScale, List<RcsAllocator.Actuator> actuators) {
        if (limits.isEmpty() && actuators.isEmpty()
                || translation.lengthSquared() == 0 && torque.lengthSquared() <= wheelLimit * wheelLimit) {
            return new Command(List.of(), RcsAllocator.limit(new Vector3d(torque), wheelLimit), List.of());
        }
        var jets = limits.stream().map(limit -> limit.thruster().jet(center, limit.actualOpening(deviceScale))).toList();
        var force = new Vector3d(translation);
        if (force.lengthSquared() > 0) {
            double opening = Math.min(1, force.length());
            force.normalize();
            double fullThrust = opening < 1 - 1e-9
                    ? RcsAllocator.translationThrust(jets, force, wheelLimit, false) : RcsAllocator.availableAlong(jets, force);
            force.mul(fullThrust * opening);
        }
        var result = RcsAllocator.allocate(jets, force, torque, wheelLimit, actuators, center);
        var firings = new ArrayList<Firing>();
        for (int i = 0; i < result.openings().length; i++) {
            if (result.openings()[i] > 0) {
                var limit = limits.get(i);
                firings.add(new Firing(limit.thruster(), limit.opening() * result.openings()[i]));
            }
        }
        return new Command(firings, result.wheelTorque(), result.deflections());
    }

    static List<Thruster> mounts(ShipDesign design, int[] groups) {
        var mounts = new ArrayList<Thruster>();
        for (int index = 0; index < groups.length; index++) {
            var node = design.nodes().get(index);
            for (var thruster : node.rcs()) {
                var outlet = thruster.outlet();
                var rating = thruster.performance();
                var point = vector(node.point(outlet.point()));
                var direction = node.pose().rotation().rotate(outlet.exhaust().getOpposite()).step();
                var axis = new Vector3d(direction);
                mounts.add(new Thruster(mounts.size(), index, groups[index], point, axis, point.cross(axis, new Vector3d()),
                        rating.thrust(), StagePerformance.fuelFlow(rating.thrust(), rating.isp()), rating.electricPower()));
            }
        }
        return mounts;
    }

    public record LaunchReadings(double[] translation, Vector3dc gimbalTorque) {}

    /** Forces indexed by Direction for a fully supplied launch layout. */
    public static double[] pureTranslation(ShipDesign design, double podTorque) {
        return launchReadings(design, podTorque).translation();
    }

    public static LaunchReadings launchReadings(ShipDesign design, double podTorque) {
        int[] groups = StagePerformance.tankGroups(design);
        var mounts = mounts(design, groups);
        boolean steerable = design.nodes().stream().flatMap(node -> node.engines().stream())
                .anyMatch(engine -> engine.performance().gimbalDegrees() > 0);
        var gimbal = new Vector3d();
        if ((mounts.isEmpty() && !steerable) || design.fullMass() <= 0) {
            return new LaunchReadings(new double[0], gimbal);
        }
        var cells = new LinkedHashMap<BlockPos, ShipCollisionLayout.Cell>();
        var firstMoment = new Vector3d();
        var groupFuel = new double[groups.length];
        double electric = 0;
        double wheelTorque = 0;
        for (int i = 0; i < groups.length; i++) {
            var node = design.nodes().get(i);
            var part = node.part();
            double fuel = StagePerformance.fuelCapacity(node);
            groupFuel[groups[i]] += fuel;
            electric += StagePerformance.electricCapacity(node);
            wheelTorque += node.wheelTorque(podTorque);
            if (node.shell() != null) {
                var shell = node.shell();
                var samples = shell.massSamples();
                double area = samples.stream().mapToDouble(sample -> sample.weight()).sum();
                if (area == 0) continue;
                for (var sample : samples) {
                    var p = sample.position();
                    var cell = BlockPos.containing(node.point(new net.minecraft.world.phys.Vec3(p.x(), p.y(), p.z())));
                    firstMoment.fma(shell.mass() * sample.weight() / area, new Vector3d(cell.getX() + 0.5,
                            cell.getY() + 0.5, cell.getZ() + 0.5));
                }
                continue;
            }
            if (part == null) {
                double unassigned = node.hull().unassignedFuelPerBlock(fuel);
                node.hull().forEach((pos, material) -> {
                    var world = node.hullOrigin().offset(pos);
                    double mass = material.mass() + material.fuelCapacity() + unassigned;
                    firstMoment.add(mass * (world.getX() + 0.5),
                            mass * (world.getY() + 0.5), mass * (world.getZ() + 0.5));
                });
                continue;
            }
            var partCells = ShipCollisionLayout.rasterize(part, node.pose().origin(), node.pose().rotation());
            ShipCollisionLayout.addPart(cells, partCells, part.properties().mass() + fuel);
        }
        cells.forEach((pos, cell) -> firstMoment.fma(cell.mass(), vector(cell.center(pos))));
        var center = firstMoment.div(design.fullMass());
        boolean powered = electric > 0;
        for (int i = 0; i < groups.length; i++) {
            if (groupFuel[groups[i]] <= 0) continue;
            var node = design.nodes().get(i);
            for (var engine : node.engines()) {
                if (engine.performance().gimbalDegrees() == 0 || engine.electricPower() > 0 && !powered) continue;
                var point = vector(node.point(engine.outlet().point()));
                RcsAllocator.Actuator.gimbal(i, point, vector(node.thrustDirection(engine)), engine.performance().lateralThrust())
                        .addTorqueLimits(center, gimbal);
            }
        }
        if (mounts.isEmpty()) return new LaunchReadings(new double[0], gimbal);
        var jets = mounts.stream().filter(mount -> mount.supplied(groupFuel, powered)).map(mount -> mount.jet(center)).toList();
        var directions = Direction.values();
        var forces = new double[directions.length];
        for (Direction direction : directions) {
            forces[direction.ordinal()] = RcsAllocator.pureThrust(jets, new Vector3d(direction.step()), wheelTorque);
        }
        return new LaunchReadings(forces, gimbal);
    }

    private static Vector3d vector(net.minecraft.world.phys.Vec3 point) {
        return new Vector3d(point.x, point.y, point.z);
    }
}
