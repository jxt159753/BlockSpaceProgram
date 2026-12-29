package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.HullDockingPort;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Docking ports and exact, quarter-grid transforms between ship layouts. */
public final class ShipDocking {
    public static final double READING_RANGE = 200;

    private ShipDocking() {}

    public record PortKey(int node, int marker) {
        PortKey at(int index) {
            return new PortKey(index, marker);
        }
    }

    /** Current pose and extra point velocity in root coordinates. The Port itself retains construction geometry. */
    public record Mount(Vec3 center, Quaterniondc rotation, Vec3 velocity) {}

    public record Port(Endpoint endpoint, Vec3 center, Direction normal, Direction tangent, int size, @Nullable Mount mount) {
        public Port(Endpoint endpoint, Vec3 center, Direction normal, Direction tangent, int size) {
            this(endpoint, center, normal, tangent, size, null);
        }

        public Port mounted(Mount attachment) {
            return new Port(endpoint, center, normal, tangent, size, attachment);
        }

        public PortKey key() {
            return new PortKey(endpoint.node(), endpoint.marker());
        }
    }

    public record PortPair(PortKey own, PortKey target) {}

    public record PositionedPort(Port port, Vec3 position, Vec3 velocity, Quaterniondc orientation) {
        Quaterniond relativeTo(PositionedPort base) {
            return base.orientation.difference(orientation, new Quaterniond());
        }
    }

    public record PortLayout(double mass, boolean hull, Vec3 localCenter, List<Port> ports) {}

    public record Craft(UUID id, boolean piloted, double mass, boolean hull, Vec3 center, Vec3 origin, Vec3 velocity,
                        Vec3 angularVelocity, Quaterniondc orientation, List<Port> ports) {
        public PositionedPort place(Port port) {
            return ShipDocking.place(port, center, origin, velocity, angularVelocity, orientation);
        }

        public PortLayout portLayout() {
            return new PortLayout(mass, hull, vec(orientation.transformInverse(vector(center.subtract(origin)))), ports);
        }

        public Craft extrapolate(double seconds) {
            if (seconds <= 0) {
                return this;
            }
            var nextCenter = center.add(velocity.scale(seconds));
            double spin = angularVelocity.length();
            var change = spin > 0 ? new Quaterniond().rotateAxis(spin * seconds, vector(angularVelocity)) : new Quaterniond();
            var nextOrigin = nextCenter.add(vec(change.transform(vector(origin.subtract(center)))));
            return new Craft(id, piloted, mass, hull, nextCenter, nextOrigin, velocity, angularVelocity,
                    change.mul(orientation).normalize(), ports);
        }

    }

    public record Approach(PortPair pair, DockingGeometry.Reading reading, Quaterniondc ownHeading) {}

    static PositionedPort place(Port port, Vec3 center, Vec3 origin, Vec3 velocity, Vec3 angularVelocity,
            Quaterniondc orientation) {
        var mount = port.mount();
        var position = origin.add(vec(orientation.transform(vector(mount == null ? port.center() : mount.center()))));
        var speed = velocity.add(angularVelocity.cross(position.subtract(center)));
        if (mount == null) return new PositionedPort(port, position, speed, orientation);
        return new PositionedPort(port, position, speed.add(vec(orientation.transform(vector(mount.velocity())))),
                orientation.mul(mount.rotation(), new Quaterniond()));
    }

    public static Port mounted(Port port, Vec3 center, Vec3 origin, Vec3 velocity, Vec3 angularVelocity,
            Quaterniondc orientation, Vec3 position, Vec3 speed, Quaterniondc segmentOrientation) {
        var offset = orientation.transformInverse(vector(position.subtract(origin)));
        var extra = speed.subtract(velocity).subtract(angularVelocity.cross(position.subtract(center)));
        return port.mounted(new Mount(vec(offset), orientation.difference(segmentOrientation, new Quaterniond()),
                vec(orientation.transformInverse(vector(extra)))));
    }

    public static boolean isPrimary(UUID first, boolean firstPiloted, double firstMass,
            UUID second, boolean secondPiloted, double secondMass) {
        if (firstPiloted != secondPiloted) {
            return firstPiloted;
        }
        return firstMass > secondMass || firstMass == secondMass && first.compareTo(second) < 0;
    }

    @Nullable
    public static Approach approach(Craft own, Craft target, WorldWrapping.XAxis wrapping, @Nullable PortPair selected) {
        return approach(own, target, own.velocity.subtract(target.velocity), wrapping, selected);
    }

    @Nullable
    public static Approach approach(Craft own, Craft target, Vec3 relativeVelocity, WorldWrapping.XAxis wrapping,
            @Nullable PortPair selected) {
        var velocityCorrection = relativeVelocity.subtract(own.velocity.subtract(target.velocity));
        boolean ownPrimary = isPrimary(own.id, own.piloted, own.mass, target.id, target.piloted, target.mass);
        var ownPorts = own.ports.stream().filter(port -> selected == null || port.key().equals(selected.own()))
                .map(own::place).toList();
        if (ownPorts.isEmpty()) {
            return null;
        }
        Approach best = null;
        double bestMiss = Double.POSITIVE_INFINITY;
        for (var targetPort : target.ports) {
            if (selected != null && !targetPort.key().equals(selected.target())) {
                continue;
            }
            var positioned = target.place(targetPort);
            var normal = direction(positioned.orientation(), targetPort.normal());
            for (var ownPort : ownPorts) {
                var port = ownPort.port();
                if (port.size() != targetPort.size()) {
                    continue;
                }
                var offset = vector(wrapping.delta(positioned.position(), ownPort.position()));
                var velocity = vector(ownPort.velocity().subtract(positioned.velocity()).add(velocityCorrection));
                double miss = DockingGeometry.projectedMissSquared(offset, velocity, normal);
                if (miss > bestMiss) {
                    continue;
                }
                var relative = ownPrimary ? positioned.relativeTo(ownPort) : ownPort.relativeTo(positioned);
                var frame = ownPrimary ? nearestAlignment(port, targetPort, relative, 0, target.hull)
                        : nearestAlignment(targetPort, port, relative, 0, own.hull);
                if (frame == null) {
                    continue;
                }
                var rotation = new Quaterniond(PartPose.orientation(frame.rotation())).normalize();
                var heading = new Quaterniond(positioned.orientation()).mul(ownPrimary ? rotation.conjugate() : rotation);
                if (port.mount() != null) heading.div(port.mount().rotation());
                heading.normalize();
                double angle = DockingGeometry.angleDegrees(own.orientation, heading);
                if (best == null || miss < bestMiss || angle < best.reading().angleDegrees()) {
                    var tangent = direction(positioned.orientation(), targetPort.tangent());
                    var reading = DockingGeometry.measure(offset, velocity, normal, tangent, angle);
                    best = new Approach(new PortPair(port.key(), targetPort.key()), reading, heading);
                    bestMiss = miss;
                }
            }
        }
        return best;
    }

    private static Vector3d direction(Quaterniondc rotation, Direction axis) {
        return rotation.transform(new Vector3d(axis.getStepX(), axis.getStepY(), axis.getStepZ()));
    }

    private static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }

    private static Vec3 vec(Vector3d value) {
        return new Vec3(value.x, value.y, value.z);
    }

    record CaptureLimits(double distance, double speed, double angle) {
        @Nullable
        CaptureLimits softCapture(double distance, double speed, double angle) {
            return distance == 0 ? null : new CaptureLimits(Math.max(distance, this.distance), Math.max(speed, this.speed),
                    Math.max(angle, this.angle));
        }
    }

    static List<Port> openPorts(ShipDesign design, BitSet damage, Set<PortKey> released) {
        var ports = new ArrayList<Port>();
        for (int index = 0; index < design.nodes().size(); index++) {
            var node = design.nodes().get(index);
            if (damage.get(index)) {
                continue;
            }
            int markers = node.part() != null ? node.part().connectors().size() : hullPorts(node).size();
            for (int marker = 0; marker < markers; marker++) {
                var port = port(node, index, marker);
                if (port != null && !released.contains(port.key()) && !design.isMarkerUsed(index, marker)) {
                    ports.add(port);
                }
            }
        }
        return ports;
    }

    private static List<HullDockingPort> hullPorts(Node node) {
        var summary = node.hull() == null ? null : node.hull().summary();
        return summary == null ? List.of() : summary.dockingPorts();
    }

    @Nullable
    private static Port port(Node node, int index, int marker) {
        if (marker < 0) {
            return null;
        }
        if (node.part() != null) {
            var connectors = node.part().connectors();
            if (marker >= connectors.size() || !connectors.get(marker).kind().dockable()) {
                return null;
            }
            var connector = connectors.get(marker);
            return port(node, index, marker, connector.center(), connector.normal(), PartConnector.tangent(connector.normal()),
                    connector.sizeQuarters());
        }
        var ports = hullPorts(node);
        if (marker >= ports.size()) {
            return null;
        }
        var ring = ports.get(marker);
        return port(node, index, marker, ring.center(), ring.normal(), ring.tangent(), ring.size() * 4);
    }

    private static Port port(Node node, int index, int marker, Vec3 center, Direction normal, Direction tangent, int size) {
        var rotation = node.pose().rotation();
        return new Port(new Endpoint(index, marker, normal, center), node.point(center), rotation.rotate(normal),
                rotation.rotate(tangent), size);
    }

    static boolean validLink(Node first, Node second, Link link) {
        if (link.surface() || !link.cutFaces().isEmpty()) {
            return false;
        }
        var a = port(first, link.first().node(), link.first().marker());
        var b = port(second, link.second().node(), link.second().marker());
        return a != null && b != null && a.size() == b.size() && a.normal() == b.normal().getOpposite()
                && a.center().distanceToSqr(b.center()) == 0
                && matchesEndpoint(a, link.first()) && matchesEndpoint(b, link.second());
    }

    private static boolean matchesEndpoint(Port port, Endpoint endpoint) {
        return port.endpoint().normal() == endpoint.normal() && port.endpoint().anchor().distanceToSqr(endpoint.anchor()) == 0;
    }

    @Nullable
    static PartPose capture(Port first, Port second, Quaterniondc relative, Vec3 separation, Vec3 relativeSpeed,
            CaptureLimits limits) {
        return capture(first, second, relative, separation, relativeSpeed, limits, false);
    }

    @Nullable
    static PartPose capture(Port first, Port second, Quaterniondc relative, Vec3 separation, Vec3 relativeSpeed,
            CaptureLimits limits, boolean incomingHull) {
        if (first.size() != second.size() || separation.lengthSqr() > limits.distance * limits.distance
                || relativeSpeed.lengthSqr() > limits.speed * limits.speed) {
            return null;
        }
        return nearestAlignment(first, second, relative, Math.cos(Math.toRadians(limits.angle) / 2), incomingHull);
    }

    @Nullable
    private static PartPose nearestAlignment(Port first, Port second, Quaterniondc relative, double bestDot,
            boolean incomingHull) {
        PartPose best = null;
        for (int turns = 0; turns < 4; turns++) {
            var tangent = ShipPlacement.turn(first.tangent(), first.normal(), turns);
            var rotation = PartPose.align(second.normal(), second.tangent(), first.normal().getOpposite(), tangent);
            var candidate = new Quaterniond(PartPose.orientation(rotation)).normalize();
            double dot = Math.abs(candidate.dot(relative));
            if (dot >= bestDot) {
                Vec3 origin = first.center().subtract(PartPose.rotate(rotation, second.center()));
                var frame = new PartPose(PartPose.snap(origin), rotation);
                if (frame.position().distanceToSqr(origin) == 0 && (!incomingHull || hullAligned(frame))) {
                    best = frame;
                    bestDot = dot;
                }
            }
        }
        return best;
    }

    @Nullable
    static ShipDesign merge(ShipDesign primary, ShipDesign incoming, PartPose frame, Port first, Port second) {
        var rotation = frame.rotation();
        if (incoming.hasHull() && !hullAligned(frame)) {
            return null;
        }
        int offset = primary.nodes().size();
        int stageOffset = primary.stageCount();
        var nodes = new ArrayList<>(primary.nodes());
        for (var node : incoming.nodes()) {
            var pose = node.pose().in(frame);
            if (node.hull() == null) {
                nodes.add(node.reframe(pose, stage -> stage + stageOffset));
            } else {
                var hull = Node.hull(node.hull().rotate(rotation), BlockPos.containing(pose.position()));
                nodes.add(new Node(null, hull.pose(), shiftStage(node.engineStage(), stageOffset),
                        shiftStage(node.parachuteStage(), stageOffset), hull.hull(), null, node.recovery()));
            }
        }
        var links = new ArrayList<>(primary.links());
        for (var link : incoming.links()) {
            links.add(new Link(mergeEndpoint(incoming, frame, offset, link.first()),
                    mergeEndpoint(incoming, frame, offset, link.second()), link.surface(), link.separable(),
                    shiftStage(link.separationStage(), stageOffset), link.cutFaces().stream().map(face ->
                            new ShipDesign.CutFace(BlockPos.containing(PartPose.rotate(rotation, Vec3.atCenterOf(face.block()))),
                                    rotation.rotate(face.normal()))).toList(),
                    link.joint() == null ? null : link.joint().in(frame)));
        }
        links.add(new Link(first.endpoint(), mergeEndpoint(incoming, frame, offset, second.endpoint()), false, true, -1));
        return new ShipDesign(nodes, links, stageOffset + incoming.stageCount());
    }

    static boolean hullAligned(PartPose frame) {
        var offset = frame.origin();
        return frame.rotation().rotate(Direction.UP) == Direction.UP
                && offset.getX() % 4 == 0 && offset.getY() % 4 == 0 && offset.getZ() % 4 == 0;
    }

    private static int shiftStage(int stage, int offset) {
        return stage < 0 ? -1 : stage + offset;
    }

    private static Endpoint mergeEndpoint(ShipDesign incoming, PartPose frame, int offset, Endpoint endpoint) {
        int index = endpoint.node() + offset;
        if (incoming.nodes().get(endpoint.node()).hull() == null) {
            return endpoint.withNode(index);
        }
        // Hull rotation is baked into its blocks, so its attachment faces rotate in node coordinates.
        var rotation = frame.rotation();
        return new Endpoint(index, endpoint.marker(), rotation.rotate(endpoint.normal()), PartPose.rotate(rotation, endpoint.anchor()));
    }

    /** Per-flight negative result for construction geometry only. Other ships still need live poses and velocities. */
    static final class Closure {
        @Nullable private ShipDesign checkedDesign;
        private List<Port> checkedPorts = List.of();
        private int checkedJointLimit;

        ShipDesign close(ShipDesign design, List<Port> ports, int jointLimit, RegistryAccess registries) {
            // AssembledShipEntity.dockingPorts() replaces its immutable list on layout, damage or release changes.
            if (design == checkedDesign && ports == checkedPorts && jointLimit == checkedJointLimit) {
                return design;
            }
            var closed = closeAlignedPorts(design, ports);
            if (closed != design && ShipJoints.check(closed, jointLimit) == null
                    && closed.flightLayoutBytes(registries) <= ShipDesign.MAX_FLIGHT_LAYOUT_BYTES) {
                return closed;
            }
            checkedDesign = design;
            checkedPorts = ports;
            checkedJointLimit = jointLimit;
            return design;
        }
    }

    static ShipDesign closeAlignedPorts(ShipDesign design, BitSet damage, Set<PortKey> released) {
        return closeAlignedPorts(design, openPorts(design, damage, released));
    }

    private static ShipDesign closeAlignedPorts(ShipDesign design, List<Port> ports) {
        if (ports.size() < 2) return design;
        var links = new ArrayList<>(design.links());
        int maxLinks = design.maxFlightLinks();
        var used = new HashSet<PortKey>();
        for (int i = 0; i < ports.size(); i++) {
            var first = ports.get(i);
            if (used.contains(first.key())) {
                continue;
            }
            for (int j = i + 1; j < ports.size() && links.size() < maxLinks; j++) {
                var second = ports.get(j);
                if (first.endpoint().node() != second.endpoint().node() && first.size() == second.size()
                        && first.center().distanceToSqr(second.center()) == 0 && first.normal() == second.normal().getOpposite()
                        && !used.contains(second.key())) {
                    links.add(new Link(first.endpoint(), second.endpoint(), false, true, -1));
                    used.add(second.key());
                    break;
                }
            }
        }
        return links.size() == design.links().size() ? design : new ShipDesign(design.nodes(), links, design.stageCount());
    }
}
