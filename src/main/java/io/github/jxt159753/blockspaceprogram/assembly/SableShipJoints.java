package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody.BuildMode;
import io.github.jxt159753.blockspaceprogram.collision.ShipPlotBuild;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** One Sable plot per rigid component. The design and all per-node resources remain ship-wide. */
final class SableShipJoints {
    static final String OWNER = "BlockSpaceProgramShip";
    private static final String ORIGIN = "BlockSpaceProgramOrigin";
    private static final String BODIES = "Bodies";
    private final List<ShipJoints.Connection> links;
    private final int[] segments;
    private final JointMotion[] motors;
    private final PhysicsConstraintHandle[] constraints;
    private final List<Section> sections = new ArrayList<>();
    private double suppliedSeconds;

    private long sampledTick = Long.MIN_VALUE;
    private final double[] sampledPositions;
    private boolean massDirty;
    @Nullable private JointDynamics dynamics;

    record Section(ShipCollisionBody body, ShipFlightState state, List<Integer> members, ShipLandingGear gear) {
        Vector3d center() {
            var origin = body.plotOrigin();
            return new Vector3d(body.subLevel().getMassTracker().getCenterOfMass())
                    .sub(origin.getX(), origin.getY(), origin.getZ());
        }

        Vector3d worldOrigin() {
            var origin = body.plotOrigin();
            return body.subLevel().logicalPose().transformPosition(new Vector3d(origin.getX(), origin.getY(), origin.getZ()));
        }
    }

    private SableShipJoints(ShipDesign design, CompoundTag saved) {
        links = ShipJoints.connections(design);
        segments = links.isEmpty() ? new int[0] : ShipJoints.segmentIndices(design);
        motors = JointSnapshot.read(links, saved);
        constraints = new PhysicsConstraintHandle[motors.length];
        sampledPositions = new double[motors.length];
    }

    SableShipJoints(AssembledShipEntity ship, ServerLevel level, ShipDesign design, ShipFlightState state,
            Vector3dc worldOrigin, Quaterniondc orientation, BuildMode mode, @Nullable ShipCollisionBody savedRoot,
            CompoundTag saved) {
        this(design, saved);
        var frames = JointFrames.resolve(new JointFrames.Frame(worldOrigin, orientation), links, segments,
                i -> motors[i].position());
        var groups = links.isEmpty() ? List.of(List.<Integer>of()) : ShipJoints.segments(design);
        var plots = saved.getCompound(BODIES);
        var allocated = new ArrayList<ShipCollisionBody>();
        try {
            for (int i = 0; i < groups.size(); i++) {
                var members = groups.get(i);
                var physical = segmentState(design, state, members);
                var blocks = SmoothTankHulls.plotBlocks(physical.layout(), physical.hull());
                var body = savedRoot;
                if (savedRoot != null && i != 0) {
                    body = loadPlot(level, plots, i, ship.getUUID());
                }
                if (body == null) {
                    body = ShipCollisionBody.spawn(level, ship.getName().getString(), physical.cells(), blocks,
                            physical.airMass(), frames[i].origin(), frames[i].rotation(), mode);
                    allocated.add(body);
                    markOwner(ship, body);
                } else {
                    body.restoreBlocks(physical.cells(), blocks, physical.airMass());
                }
                addSection(design, physical, members, body);
            }
        } catch (RuntimeException error) {
            allocated.forEach(ShipCollisionBody::remove);
            throw error;
        }
    }

    private ShipFlightState segmentState(ShipDesign design, ShipFlightState state, List<Integer> members) {
        if (links.isEmpty()) return state;
        var layout = design.subset(members, ShipJoints.activeLinks(design), BlockPos.ZERO);
        return state.fragment(layout, members, ShipDesign.indices(design.nodes().size(), members),
                state.stage(), ShipDockingState.EMPTY);
    }

    private static void markOwner(AssembledShipEntity ship, ShipCollisionBody body) {
        var tag = new CompoundTag();
        tag.putUUID(OWNER, ship.getUUID());
        tag.putLong(ORIGIN, body.plotOrigin().asLong());
        body.subLevel().setUserDataTag(tag);
    }

    private void addSection(ShipDesign design, ShipFlightState physical, List<Integer> members, ShipCollisionBody body) {
        int segment = sections.size();
        var gear = new ShipLandingGear(design, node -> !articulated() || segments[node] == segment);
        sections.add(new Section(body, physical, members, gear));
    }

    /** Keep all rigid segments private until every segment can be published in the same tick. */
    static final class Construction {
        private final AssembledShipEntity ship;
        private final ShipFlightState state;
        private final SableShipJoints joints;
        private final List<List<Integer>> groups;
        private final List<ShipPlotBuild> plots = new ArrayList<>();
        private final List<ShipFlightState> states = new ArrayList<>();
        @Nullable private final ShipCollisionBody root;
        private final CompoundTag saved;
        private ShipCollisionBody.HullLayout layout;
        private long preparationNanos;
        private int segment;

        Construction(AssembledShipEntity ship, ShipFlightState state, @Nullable ShipCollisionBody root, CompoundTag saved) {
            this.ship = ship;
            this.state = state;
            this.root = root;
            this.saved = saved.getCompound(BODIES);
            joints = new SableShipJoints(state.layout(), saved);
            groups = joints.articulated() ? ShipJoints.segments(state.layout()) : List.of(List.of());
        }

        boolean advance(long deadline) {
            if (segment == groups.size()) return true;
            if (states.size() == segment) {
                long started = System.nanoTime();
                var physical = joints.segmentState(state.layout(), state, groups.get(segment));
                var blocks = SmoothTankHulls.plotBlocks(physical.layout(), physical.hull());
                layout = new ShipCollisionBody.HullLayout(physical.cells(), blocks, physical.airMass());
                preparationNanos += System.nanoTime() - started - (physical == state ? 0 : physical.projectionNanos());
                states.add(physical);
                return false;
            }
            if (plots.size() == segment) {
                var level = (ServerLevel) ship.level();
                var previous = root == null || segment == 0 ? root : loadPlot(level, saved, segment, ship.getUUID());
                plots.add(ShipPlotBuild.begin(level, ship.getName().getString(), layout, previous));
            }
            // A phase change returns control to the queue. In particular, never start the first
            // lighting update with only the remainder of a heightmap slice.
            if (System.nanoTime() >= deadline || !plots.get(segment).step(deadline)) return false;
            return ++segment == groups.size();
        }

        long writeNanos() {
            return plots.stream().mapToLong(ShipPlotBuild::writeNanos).sum();
        }

        long collisionNanos() {
            return preparationNanos + plots.stream().mapToLong(ShipPlotBuild::collisionNanos).sum();
        }

        long projectionNanos() {
            long result = state.projectionNanos();
            if (joints.articulated()) result += states.stream().mapToLong(ShipFlightState::projectionNanos).sum();
            return result;
        }

        SableShipJoints finish(Vector3dc origin, Quaterniondc rotation) {
            var frames = JointFrames.resolve(new JointFrames.Frame(origin, rotation), joints.links, joints.segments,
                    i -> joints.motors[i].position());
            for (int i = 0; i < groups.size(); i++) {
                var body = plots.get(i).finish(frames[i].origin(), frames[i].rotation());
                markOwner(ship, body);
                joints.addSection(state.layout(), states.get(i), groups.get(i), body);
            }
            return joints;
        }

        void cancel() {
            plots.forEach(ShipPlotBuild::cancel);
        }
    }

    @Nullable
    private static ShipCollisionBody loadPlot(ServerLevel level, CompoundTag plots, int index, UUID owner) {
        var key = Integer.toString(index);
        if (!plots.hasUUID(key)) return null;
        var container = SubLevelContainer.getContainer(level);
        if (!(container.getSubLevel(plots.getUUID(key)) instanceof ServerSubLevel plot) || plot.isRemoved()) {
            return null;
        }
        var tag = plot.getUserDataTag();
        if (tag == null || !tag.hasUUID(OWNER) || !owner.equals(tag.getUUID(OWNER)) || !tag.contains(ORIGIN)) {
            throw new IllegalStateException("Saved joint segment belongs to a different ship");
        }
        var origin = BlockPos.of(tag.getLong(ORIGIN));
        if (!plot.getPlot().contains(new net.minecraft.world.level.ChunkPos(origin))) {
            throw new IllegalStateException("Saved joint segment origin is outside its plot");
        }
        return new ShipCollisionBody(container, plot, origin);
    }

    static List<ShipCollisionBody> savedPlots(ShipCollisionBody root, CompoundTag saved, UUID owner) {
        var result = new ArrayList<ShipCollisionBody>();
        result.add(root);
        var plots = saved.getCompound(BODIES);
        for (int i = 1; i < plots.size(); i++) {
            var body = loadPlot(root.subLevel().getLevel(), plots, i, owner);
            if (body != null) result.add(body);
        }
        return result;
    }

    static void discardSaved(ServerLevel level, UUID owner, UUID root, CompoundTag saved) {
        SableShipFlight.discardSavedBody(level, root, owner);
        var bodies = saved.getCompound(BODIES);
        for (var key : bodies.getAllKeys()) {
            if (bodies.hasUUID(key)) SableShipFlight.discardSavedBody(level, bodies.getUUID(key), owner);
        }
    }

    Section editedSection(int segment, ShipFlightState state) {
        var design = state.layout();
        var current = sections.get(segment);
        var members = current.members();
        var physical = state;
        if (articulated()) {
            var layout = design.subset(members, ShipJoints.activeLinks(design), BlockPos.ZERO);
            physical = state.fragment(layout, members, ShipDesign.indices(design.nodes().size(), members),
                    state.stage(), ShipDockingState.EMPTY);
        }
        var gear = new ShipLandingGear(design, node -> !articulated() || segments[node] == segment);
        return new Section(current.body(), physical, members, gear);
    }

    void invalidateMass() {
        massDirty = true;
    }

    private boolean moved() {
        for (int i = 0; i < motors.length; i++) {
            double epsilon = axis(links.get(i).joint()) == ConstraintJointAxis.ANGULAR_X ? 1 : 0.05;
            double change = Math.abs(motors[i].position() - sampledPositions[i]);
            if (change >= epsilon || !motors[i].moving() && change > epsilon * 0.1) return true;
        }
        return false;
    }

    @Nullable
    JointDynamics sample(long tick, ShipFlightState state) {
        if (!articulated()) return null;
        if (dynamics == null || sampledTick != tick && (massDirty || moved())) {
            var bodies = new ArrayList<JointDynamics.Body>(sections.size());
            var root = root().subLevel().logicalPose();
            var origin = sections.getFirst().worldOrigin();
            for (var section : sections) {
                var plot = section.body().subLevel();
                var data = plot.getMassTracker();
                var relative = root.orientation().difference(plot.logicalPose().orientation(), new Quaterniond());
                var translation = root.orientation().transformInverse(section.worldOrigin().sub(origin));
                bodies.add(new JointDynamics.Body(new JointFrames.Frame(translation, relative), data.getMass(),
                        section.center(), new Matrix3d(data.getInertiaTensor())));
            }
            dynamics = new JointDynamics(bodies, segments);
            sampledTick = tick;
            for (int i = 0; i < motors.length; i++) sampledPositions[i] = motors[i].position();
            massDirty = false;
        }
        dynamics.clear();
        state.setDynamics(dynamics);
        return dynamics;
    }

    double mass() {
        double mass = 0;
        for (var section : sections) mass += section.body().subLevel().getMassTracker().getMass();
        return mass;
    }

    @Nullable
    private static SubLevel plot(AssembledShipEntity ship, int node) {
        var id = ship.jointPlotId(ship.rigidSegment(node));
        var container = SubLevelContainer.getContainer(ship.level());
        return id == null || container == null ? null : container.getSubLevel(id);
    }

    static Vec3 attachment(AssembledShipEntity ship, int node, Vec3 point) {
        var root = Sable.HELPER.getContaining(ship);
        var plot = plot(ship, node);
        if (plot == null || root == null) return point;
        var origin = ship.activeFlight() != null ? ship.activeFlight().jointBody(node).plotOrigin()
                : plot.getPlot().getCenterBlock();
        var world = plot.logicalPose().transformPosition(point.add(Vec3.atLowerCornerOf(origin)));
        var local = root.logicalPose().transformPositionInverse(vector(world));
        return new Vec3(local.x, local.y, local.z).subtract(ship.position());
    }

    static void rotateControls(AssembledShipEntity ship, int node, Quaterniond controls) {
        var root = Sable.HELPER.getContaining(ship);
        var plot = plot(ship, node);
        if (plot != null && root != null) {
            controls.premul(root.logicalPose().orientation().difference(plot.logicalPose().orientation(), new Quaterniond()));
        }
    }

    boolean articulated() {
        return motors.length != 0;
    }

    List<Section> sections() {
        return sections;
    }

    ShipCollisionBody root() {
        return sections.getFirst().body();
    }

    ShipCollisionBody body(int node) {
        return articulated() ? sections.get(segments[node]).body() : root();
    }

    @Nullable
    Section find(@Nullable SubLevel plot) {
        if (plot == null) return null;
        for (var section : sections) {
            if (section.body().subLevel() == plot) return section;
        }
        return null;
    }

    boolean adjacent(SubLevel first, SubLevel second) {
        for (var link : links) {
            var base = body(link.base()).subLevel();
            var active = body(link.active()).subLevel();
            if (base == first && active == second || base == second && active == first) return true;
        }
        return false;
    }

    CompoundTag ids() {
        var ids = new CompoundTag();
        for (int i = 1; i < sections.size(); i++) {
            ids.putUUID(Integer.toString(i), sections.get(i).body().subLevel().getUniqueId());
            ids.putInt("OriginY" + i, sections.get(i).body().plotOrigin().getY());
        }
        return ids;
    }

    CompoundTag save() {
        var saved = JointSnapshot.write(motors);
        if (articulated()) saved.put(BODIES, ids());
        return saved;
    }

    CompoundTag fragment(int[] indices) {
        return JointSnapshot.fragment(links, motors, indices);
    }

    CompoundTag docked(SableShipJoints incoming) {
        return JointSnapshot.docked(motors, incoming.motors);
    }

    void ticket(SubLevelLoadingTicketType<Unit> type, boolean enabled) {
        for (var section : sections) {
            var body = section.body();
            if (enabled) body.container().addForceLoadTicket(body.subLevel(), type, Unit.INSTANCE);
            else body.container().removeForceLoadTicket(body.subLevel(), type, Unit.INSTANCE);
        }
    }

    boolean grounded() {
        for (var section : sections) if (section.gear().grounded()) return true;
        return false;
    }

    boolean consumeLegSupport() {
        boolean supported = false;
        for (var section : sections) supported |= section.gear().consumeSupport();
        return supported;
    }

    boolean hasGroundContact(ShipFlightState state, boolean fullyExtended) {
        boolean checked = false;
        for (var section : sections) {
            if (!section.gear().hasLegs()) continue;
            checked = true;
            boolean supported = section.gear().hasGroundContact(section.body(), state, fullyExtended);
            if (supported != fullyExtended) return supported;
        }
        return checked && fullyExtended;
    }

    boolean atZero() {
        for (var motor : motors) if (!motor.atZero()) return false;
        return true;
    }

    List<ShipJoints.Reading> readings() {
        var result = new ArrayList<ShipJoints.Reading>(motors.length);
        for (int i = 0; i < motors.length; i++) result.add(motors[i].reading(i + 1));
        return List.copyOf(result);
    }

    boolean command(int number, String mode, double value, double speed, BitSet damaged) {
        if (number < 1 || number > links.size()) return false;
        var link = links.get(number - 1);
        if (damaged.get(link.base()) || damaged.get(link.active())) return false;
        var motor = motors[number - 1];
        return switch (mode) {
            case "target" -> motor.moveTo(value, speed == 0 ? motor.speed() : speed);
            case "speed" -> motor.setSpeed(value);
            case "spin" -> motor.spin(value);
            case "stop" -> motor.stop();
            default -> false;
        };
    }

    void detach() {
        for (int i = 0; i < constraints.length; i++) {
            var handle = constraints[i];
            if (handle != null && handle.isValid()) handle.remove();
            constraints[i] = null;
        }
    }

    private static Vector3d pivot(ShipCollisionBody body, ShipJoint joint) {
        var origin = body.plotOrigin();
        return JointFrames.pivot(joint).add(origin.getX(), origin.getY(), origin.getZ());
    }

    private static ConstraintJointAxis axis(ShipJoint joint) {
        return joint.performance().kind() == JointPerformance.Kind.ROTARY
                ? ConstraintJointAxis.ANGULAR_X : ConstraintJointAxis.LINEAR_X;
    }

    private PhysicsConstraintHandle create(ShipCollisionBody base, ShipCollisionBody child, ShipJoint joint) {
        var first = base.subLevel();
        var second = child.subLevel();
        var a = pivot(base, joint);
        var b = pivot(child, joint);
        var direction = JointFrames.axis(joint);
        var profile = joint.performance();
        var pipeline = base.pipeline();
        if (profile.min().isEmpty()) {
            return pipeline.addConstraint(first, second, new RotaryConstraintConfiguration(a, b, direction, direction));
        }
        var free = axis(joint);
        var locked = EnumSet.complementOf(EnumSet.of(free));
        var frame = new Quaterniond().rotationTo(new Vector3d(1, 0, 0), direction);
        var handle = pipeline.addConstraint(first, second, new GenericConstraintConfiguration(a, b, frame, frame, locked));
        double scale = free == ConstraintJointAxis.ANGULAR_X ? Math.PI / 180 : 1;
        handle.setLimit(free, scale * profile.min().orElseThrow(), scale * profile.max().orElseThrow());
        return handle;
    }

    /** Motor loads share the same power-limited intervals as all ordinary devices on the bus. */
    SeatPower demand(SeatPower seats) {
        suppliedSeconds = 0;
        double watts = 0;
        for (int i = 0; i < motors.length; i++) {
            if (motors[i].moving()) watts += links.get(i).joint().performance().power();
        }
        if (watts == 0) return seats;
        double requested = watts;
        return SeatPower.combine(List.of(seats, new SeatPower(watts, energy -> suppliedSeconds += energy / requested)));
    }

    void step(double seconds, BitSet damaged) {
        for (int i = 0; i < motors.length; i++) {
            var link = links.get(i);
            var joint = link.joint();
            var base = body(link.base());
            var child = body(link.active());
            if (base.subLevel().isRemoved() || child.subLevel().isRemoved()) continue;
            var a = base.subLevel().logicalPose();
            var b = child.subLevel().logicalPose();
            var motor = motors[i];
            var direction = JointFrames.axis(joint);
            double measured = joint.performance().kind() == JointPerformance.Kind.ROTARY
                    ? JointMotion.twist(a.orientation(), b.orientation(), direction)
                    : JointMotion.travel(a.orientation(), a.transformPosition(pivot(base, joint)),
                            b.transformPosition(pivot(child, joint)), direction);
            motor.measure(measured, damaged.get(link.base()) || damaged.get(link.active()));
            var handle = constraints[i];
            if (handle == null || !handle.isValid()) {
                constraints[i] = handle = create(base, child, joint);
                handle.setContactsEnabled(false);
            }
            double duration = joint.performance().power() > 0 ? Math.min(seconds, suppliedSeconds) : seconds;
            handle.setMotor(axis(joint), motor.advance(duration), 1_000_000, 2_000, true, joint.performance().maxEffort());
            if (duration > 0 && motor.moving()) {
                base.pipeline().wakeUp(base.subLevel());
                child.pipeline().wakeUp(child.subLevel());
            }
        }
        suppliedSeconds = 0;
    }

    /** Translate and rotate all segments about the root COM without changing joint angles. */
    void setMotion(SableShipFlight.Motion motion) {
        var root = root().subLevel().logicalPose();
        var offset = new Vector3d(root.position());
        var delta = motion.orientation().mul(root.orientation().conjugate(new Quaterniond()), new Quaterniond());
        var spin = vector(motion.angularVelocity());
        for (var section : sections) {
            var body = section.body();
            var plot = body.subLevel();
            var pose = plot.logicalPose();
            var relative = delta.transform(pose.position().sub(offset, new Vector3d()));
            var center = vector(motion.center()).add(relative);
            var velocity = vector(motion.velocity()).add(spin.cross(relative, new Vector3d()));
            move(body, center, JointFrames.transferredOrientation(delta, pose.orientation()), velocity, spin);
        }
    }

    static void move(ShipCollisionBody body, Vector3dc center, Quaterniondc orientation, Vector3dc velocity, Vector3dc spin) {
        var plot = body.subLevel();
        var pipeline = body.pipeline();
        pipeline.teleport(plot, center, orientation);
        pipeline.resetVelocity(plot);
        pipeline.addLinearAndAngularVelocity(plot, velocity, spin);
        pipeline.wakeUp(plot);
        plot.updateLastPose();
        plot.updateBoundingBox();
    }

    private static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }
}
