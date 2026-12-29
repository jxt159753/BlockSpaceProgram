package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Each leg uses its own terrain contact. Only its mount has a solid collision shape. */
final class ShipLandingGear {
    private static final double LEVEL_SPEED_SQUARED = 0.2 * 0.2;
    private static final double LEVEL_RATE = 0.5;
    private static final double FOOT_FRICTION = 0.65;
    private static final double FOOT_SLIP_DAMPING = 12;

    private final List<Leg> legs;
    private final LandingSuspension.LegContact support = new LandingSuspension.LegContact();
    private double stationarySeconds;
    private boolean leveling;

    ShipLandingGear(ShipDesign design) {
        this(design, node -> true);
    }

    ShipLandingGear(ShipDesign design, IntPredicate includes) {
        legs = ShipLandingLeg.mounts(design).stream().filter(mount -> includes.test(mount.node())).map(Leg::new).toList();
    }

    boolean hasLegs() {
        return !legs.isEmpty();
    }

    boolean grounded() {
        return support.grounded();
    }

    boolean consumeSupport() {
        return support.consumeSupport();
    }

    boolean hasGroundContact(ShipCollisionBody body, ShipFlightState state, boolean allFullyExtended) {
        return hasGroundContact(body, state, allFullyExtended, pos -> true);
    }

    boolean hasGroundContact(ShipCollisionBody body, ShipFlightState state, boolean allFullyExtended,
            Predicate<BlockPos> surface) {
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var origin = Vec3.atLowerCornerOf(body.plotOrigin());
        if (legs.isEmpty()) {
            return false;
        }
        for (Leg leg : legs) {
            var mount = leg.mount;
            if (state.isDamaged(mount.node())) {
                continue;
            }
            var deployment = mount.deployment(allFullyExtended ? 1 : state.landingLegs().progress(mount));
            boolean supported = false;
            if (deployment.stroke() > 0) {
                Vec3 anchor = pose.transformPosition(origin.add(mount.anchor()));
                var direction = JOMLConversion.toMojang(pose.orientation().transform(deployment.direction(), new Vector3d()));
                var hit = terrain(subLevel.getLevel(), mount, anchor, direction, deployment.length());
                supported = hit != null && hit.getDirection().getStepY() > 0 && surface.test(hit.getBlockPos());
            }
            if (supported != allFullyExtended) {
                return supported;
            }
        }
        return allFullyExtended;
    }

    boolean addImpulse(SableShipJoints.Section section, ShipFlightState state, Vector3dc center, Vector3dc linearVelocity,
            Vector3dc angularVelocity, Vector3dc gravity, boolean lifting, boolean protectFromImpact, double loadFallSpeed,
            double seconds, Vector3d impulse, Vector3d moment) {
        support.beginStep();
        double gravityStrength = gravity.length();
        if (legs.isEmpty()) {
            return false;
        }
        var subLevel = section.body().subLevel();
        var pose = subLevel.logicalPose();
        var level = subLevel.getLevel();
        var wrapping = WorldWrapping.in(level);
        var up = gravityStrength > 0 ? gravity.mul(-1 / gravityStrength, new Vector3d()) : new Vector3d();
        var contacts = new ArrayList<Contact>();
        int working = 0;
        boolean moving = false;
        for (Leg leg : legs) {
            if (state.isDamaged(leg.mount.node())) {
                continue;
            }
            var deploymentState = state.landingLegs();
            double before = deploymentState.progress(leg.mount);
            double progress = deploymentState.advance(leg.mount, seconds);
            moving |= before != progress;
            var deployment = leg.mount.deployment(progress);
            if (deployment.stroke() == 0 || gravityStrength == 0) {
                leg.touching = false;
                continue;
            }
            working++;
            Contact contact = contact(leg, deployment, pose, level, wrapping, center, linearVelocity, angularVelocity,
                    up, state, section, protectFromImpact);
            if (contact != null) {
                contacts.add(contact);
            }
        }
        if (contacts.isEmpty()) {
            for (Leg leg : legs) {
                leg.target = leg.restCompression;
            }
            stationarySeconds = 0;
            leveling = false;
            return false;
        }
        boolean adjusted = !moving && level(contacts, working, linearVelocity, center, up, lifting, loadFallSpeed, seconds);
        var massData = subLevel.getMassTracker();
        double mass = massData.getMass();
        double massPerLeg = mass / working;
        var inverseInertia = new Matrix3d(massData.getInertiaTensor()).invert();
        var orientation = pose.orientation();
        for (Contact contact : contacts) {
            Leg leg = contact.leg;
            var localArm = leg.mount.sideMounted() ? orientation.transformInverse(contact.arm, new Vector3d())
                    : JOMLConversion.toJOML(leg.mount.anchor()).sub(center);
            var localNormal = orientation.transformInverse(contact.normal, new Vector3d());
            var torque = localArm.cross(localNormal, new Vector3d());
            double inverseMass = 1 / mass + torque.dot(inverseInertia.transform(torque, new Vector3d()));
            var worldArm = orientation.transform(localArm, new Vector3d());
            var velocity = angularVelocity.cross(worldArm, new Vector3d()).add(linearVelocity);
            double closingSpeed = -velocity.dot(contact.normal);
            // A meter of compression along an angled strut is less than a meter of vertical spring travel.
            double vertical = contact.deployment.vertical();
            double strength = LandingSuspension.normalImpulse(contact.compression * vertical, leg.target * vertical,
                    leg.travel * vertical,
                    leg.mount.maxTouchdownSpeed(), massPerLeg, 1 / inverseMass, gravityStrength, closingSpeed, seconds);
            support.record(contact.supports, strength, lifting);
            if (strength == 0) {
                continue;
            }
            var force = localNormal.mul(strength);
            // The ray has no solid foot to provide friction against tangential motion.
            var slip = contact.normal.mul(closingSpeed, new Vector3d()).add(velocity);
            double speed = slip.length();
            if (speed > 0) {
                var tangent = orientation.transformInverse(slip).div(speed);
                double damping = massPerLeg * FOOT_SLIP_DAMPING * seconds;
                if (leg.mount.sideMounted()) {
                    // The wider stance acts at the actual foot. Each ray shares the body's response
                    // to tangential impulses with the other supporting rays.
                    localArm.cross(tangent, torque);
                    double response = 1 / mass + torque.dot(inverseInertia.transform(torque, new Vector3d()));
                    damping /= 1 + damping * working * response;
                }
                force.fma(-Math.min(strength * FOOT_FRICTION, damping * speed), tangent);
            }
            impulse.add(force);
            moment.add(localArm.cross(force));
        }
        return adjusted || moving;
    }

    @Nullable
    private static Contact contact(Leg leg, LandingLegDeployment.Pose deployment, Pose3dc pose, ServerLevel level,
            WorldWrapping.XAxis wrapping, Vector3dc center, Vector3dc linear, Vector3dc angular, Vector3dc up,
            ShipFlightState state, SableShipJoints.Section section, boolean protectFromImpact) {
        var mount = leg.mount;
        var orientation = pose.orientation();
        var anchor = JOMLConversion.toMojang(orientation.transform(JOMLConversion.toJOML(mount.anchor()).sub(center))
                .add(pose.position()));
        var direction = orientation.transform(deployment.direction(), new Vector3d());
        var along = JOMLConversion.toMojang(direction);
        var hit = terrain(level, mount, anchor, along, deployment.length());
        boolean wasTouching = leg.touching;
        leg.touching = hit != null;
        if (hit == null) {
            return null;
        }
        var normal = new Vector3d(hit.getDirection().step());
        var arm = JOMLConversion.toJOML(wrapping.delta(JOMLConversion.toMojang(pose.position()), hit.getLocation()));
        var velocity = angular.cross(arm, new Vector3d()).add(linear);
        double excess = wasTouching ? 0 : LandingSuspension.touchdownExcess(velocity, normal, mount.maxTouchdownSpeed());
        if (excess > 0 && !protectFromImpact) {
            var localPoint = orientation.transformInverse(arm, new Vector3d()).add(center);
            // Deployment uses whole-ship indices. The foot and the impact boxes share the moving section's frame.
            var members = section.members();
            var physical = members.isEmpty() ? state : section.state();
            int part = members.isEmpty() ? mount.node() : members.indexOf(mount.node());
            physical.recordGroundImpact(part, JOMLConversion.toJOML(hit.getLocation()), localPoint, excess);
            return null;
        }
        double distance = wrapping.delta(anchor, hit.getLocation()).dot(along);
        double compression = Math.clamp(deployment.length() - distance, 0, deployment.stroke());
        var down = orientation.transform(mount.down(), new Vector3d());
        return new Contact(leg, arm, normal, compression, down.dot(up) < -0.5 && normal.dot(up) > 0.5, deployment);
    }

    @Nullable
    private static BlockHitResult terrain(ServerLevel level, ShipLandingLeg mount, Vec3 anchor, Vec3 along, double length) {
        var start = mount.rayStart(anchor, along);
        var end = anchor.add(along.scale(length));
        BlockPos from = BlockPos.containing(start);
        BlockPos to = BlockPos.containing(end);
        if (level.hasChunksAt(Math.min(from.getX(), to.getX()), Math.min(from.getZ(), to.getZ()),
                Math.max(from.getX(), to.getX()), Math.max(from.getZ(), to.getZ()))) {
            var ray = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
            ((ClipContextExtension) ray).sable$setDoNotProject(true);
            var hit = level.clip(ray);
            if (hit.getType() == HitResult.Type.BLOCK && !hit.isInside()
                    && Vec3.atLowerCornerOf(hit.getDirection().getNormal()).dot(along) < -0.05) {
                return hit;
            }
        }
        return null;
    }

    private boolean level(List<Contact> contacts, int working, Vector3dc linear, Vector3dc center, Vector3dc up,
            boolean lifting, double loadFallSpeed, double seconds) {
        var axis = contacts.getFirst().leg.mount.down();
        boolean allDown = contacts.size() == working && contacts.stream().allMatch(contact ->
                contact.supports && contact.leg.mount.down().equals(axis));
        if (!allDown || lifting) {
            stationarySeconds = 0;
            leveling = false;
            return false;
        }
        if (!leveling) {
            stationarySeconds = linear.lengthSquared() < LEVEL_SPEED_SQUARED ? stationarySeconds + seconds : 0;
            leveling = stationarySeconds >= 1 - 1.0e-9;
        }
        // A reloaded plot can fall for a tick before its ship entity reattaches.
        double startupFall = Math.clamp(-linear.dot(up), 0, loadFallSpeed);
        boolean resume = loadFallSpeed > 0 && linear.fma(startupFall, up, new Vector3d()).lengthSquared() < LEVEL_SPEED_SQUARED;
        if ((!resume && !leveling) || contacts.stream().anyMatch(contact ->
                contact.compression == 0 || contact.compression == contact.deployment.stroke())) {
            return false;
        }

        var supports = new ArrayList<LandingSuspension.Support>(working);
        var localUp = axis.negate(new Vector3d());
        for (Contact contact : contacts) {
            var mount = contact.leg.mount;
            double extendedHeight = contact.deployment.foot(JOMLConversion.toJOML(mount.anchor()).sub(center)).dot(localUp);
            supports.add(new LandingSuspension.Support(contact.arm.dot(up) - extendedHeight
                    - contact.deployment.verticalStroke(), contact.deployment.verticalStroke()));
        }
        double height = LandingSuspension.levelHeight(supports);
        if (!Double.isFinite(height)) {
            return false;
        }
        if (resume) {
            for (int i = 0; i < contacts.size(); i++) {
                var support = supports.get(i);
                var contact = contacts.get(i);
                if (Math.abs(contact.compression * contact.deployment.vertical() - support.compressionAt(height))
                        > 0.15 * support.travel()) {
                    return false;
                }
            }
            leveling = true;
        }
        boolean adjusted = false;
        for (int i = 0; i < contacts.size(); i++) {
            Leg leg = contacts.get(i).leg;
            double target = supports.get(i).compressionAt(height) / contacts.get(i).deployment.vertical();
            double change = target - leg.target;
            if (Math.abs(change) > 1.0e-7) {
                leg.target += resume ? change : Math.clamp(change, -LEVEL_RATE * seconds, LEVEL_RATE * seconds);
                adjusted = true;
            }
        }
        return adjusted;
    }

    private record Contact(Leg leg, Vector3dc arm, Vector3dc normal, double compression, boolean supports,
                           LandingLegDeployment.Pose deployment) {}

    private static final class Leg {
        final ShipLandingLeg mount;
        final double travel;
        final double restCompression;
        double target;
        boolean touching;

        Leg(ShipLandingLeg mount) {
            this.mount = mount;
            travel = mount.deployment(1).stroke();
            restCompression = LandingSuspension.restCompression(travel);
            target = restCompression;
        }
    }
}
