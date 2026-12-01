package io.github.jxt159753.blockspaceprogram.assembly;

import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionBody;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Each leg uses its own terrain contact. Only its mount has a solid collision shape. */
final class ShipLandingGear {
    private static final double CONTACT_MARGIN = 0.05;
    private static final double LEVEL_SPEED_SQUARED = 0.2 * 0.2;
    private static final double LEVEL_RATE = 0.5;
    private static final double FOOT_FRICTION = 0.65;
    private static final double FOOT_SLIP_DAMPING = 12;

    private final List<Leg> legs;
    private double stationarySeconds;
    private boolean leveling;
    private boolean grounded;

    ShipLandingGear(ShipDesign design) {
        legs = ShipLandingLeg.mounts(design).stream().map(Leg::new).toList();
    }

    boolean grounded() {
        return grounded;
    }

    boolean addImpulse(ShipCollisionBody body, ShipFlightState state, Vector3dc center, Vector3dc linearVelocity,
            Vector3dc angularVelocity, Vector3dc gravity, boolean lifting, double loadFallSpeed,
            double seconds, Vector3d impulse, Vector3d moment) {
        grounded = false;
        double gravityStrength = gravity.length();
        if (legs.isEmpty() || gravityStrength == 0) {
            return false;
        }
        var subLevel = body.subLevel();
        var pose = subLevel.logicalPose();
        var level = subLevel.getLevel();
        var wrapping = WorldWrapping.in(level);
        var up = gravity.mul(-1 / gravityStrength, new Vector3d());
        var contacts = new ArrayList<Contact>();
        int working = 0;
        for (Leg leg : legs) {
            if (state.isDamaged(leg.mount.node())) {
                continue;
            }
            working++;
            Contact contact = contact(leg, pose, level, wrapping, center, linearVelocity, angularVelocity, up, state);
            if (contact != null) {
                contacts.add(contact);
            }
        }
        if (contacts.isEmpty()) {
            for (Leg leg : legs) {
                leg.target = LandingSuspension.restCompression(leg.mount.travel());
            }
            stationarySeconds = 0;
            leveling = false;
            return false;
        }
        boolean adjusted = level(contacts, working, linearVelocity, center, up, lifting, loadFallSpeed, seconds);
        var massData = subLevel.getMassTracker();
        double mass = massData.getMass();
        double massPerLeg = mass / working;
        var inverseInertia = new Matrix3d(massData.getInertiaTensor()).invert();
        var orientation = pose.orientation();
        for (Contact contact : contacts) {
            Leg leg = contact.leg;
            var localArm = JOMLConversion.toJOML(leg.mount.foot()).sub(center);
            var localNormal = orientation.transformInverse(contact.normal, new Vector3d());
            var torque = localArm.cross(localNormal, new Vector3d());
            double inverseMass = 1 / mass + torque.dot(inverseInertia.transform(torque, new Vector3d()));
            var worldArm = orientation.transform(localArm, new Vector3d());
            var velocity = angularVelocity.cross(worldArm, new Vector3d()).add(linearVelocity);
            double closingSpeed = -velocity.dot(contact.normal);
            double strength = LandingSuspension.normalImpulse(contact.compression, leg.target, leg.mount.travel(),
                    leg.mount.maxTouchdownSpeed(), massPerLeg, 1 / inverseMass, gravityStrength, closingSpeed, seconds);
            if (strength == 0) {
                continue;
            }
            grounded |= contact.supports && !lifting;
            var force = localNormal.mul(strength);
            // The ray has no solid foot to provide friction against tangential motion.
            var slip = contact.normal.mul(closingSpeed, new Vector3d()).add(velocity);
            double speed = slip.length();
            if (speed > 0) {
                double friction = Math.min(strength * FOOT_FRICTION, massPerLeg * speed * FOOT_SLIP_DAMPING * seconds);
                force.fma(-friction / speed, orientation.transformInverse(slip));
            }
            impulse.add(force);
            moment.add(localArm.cross(force));
        }
        return adjusted;
    }

    @Nullable
    private static Contact contact(Leg leg, Pose3dc pose, ServerLevel level, WorldWrapping.XAxis wrapping, Vector3dc center,
            Vector3dc linear, Vector3dc angular, Vector3dc up, ShipFlightState state) {
        var mount = leg.mount;
        var orientation = pose.orientation();
        var anchor = JOMLConversion.toMojang(orientation.transform(JOMLConversion.toJOML(mount.foot()).sub(center))
                .add(pose.position()));
        var direction = orientation.transform(JOMLConversion.toJOML(mount.direction()));
        var along = JOMLConversion.toMojang(direction);
        var start = anchor.add(along.scale(-CONTACT_MARGIN * mount.scale()));
        var end = anchor.add(along.scale(mount.travel()));
        BlockPos from = BlockPos.containing(start);
        BlockPos to = BlockPos.containing(end);
        boolean touching = false;
        Contact contact = null;
        if (level.hasChunksAt(Math.min(from.getX(), to.getX()), Math.min(from.getZ(), to.getZ()),
                Math.max(from.getX(), to.getX()), Math.max(from.getZ(), to.getZ()))) {
            var ray = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
            ((ClipContextExtension) ray).sable$setDoNotProject(true);
            var hit = level.clip(ray);
            var normal = new Vector3d(hit.getDirection().step());
            if (hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && normal.dot(direction) < -0.05) {
                touching = true;
                var arm = JOMLConversion.toJOML(wrapping.delta(JOMLConversion.toMojang(pose.position()), hit.getLocation()));
                var velocity = angular.cross(arm, new Vector3d()).add(linear);
                double excess = leg.touching ? 0 : LandingSuspension.touchdownExcess(velocity, normal, mount.maxTouchdownSpeed());
                if (excess > 0) {
                    state.recordImpact(mount.node(), JOMLConversion.toJOML(hit.getLocation()), excess);
                } else {
                    double distance = wrapping.delta(anchor, hit.getLocation()).dot(along);
                    double compression = Math.clamp(mount.travel() - distance, 0, mount.travel());
                    contact = new Contact(leg, arm, normal, compression,
                            direction.dot(up) < -0.5 && normal.dot(up) > 0.5);
                }
            }
        }
        leg.touching = touching;
        return contact;
    }

    private boolean level(List<Contact> contacts, int working, Vector3dc linear, Vector3dc center, Vector3dc up,
            boolean lifting, double loadFallSpeed, double seconds) {
        var axis = contacts.getFirst().leg.mount.direction();
        boolean allDown = contacts.size() == working && contacts.stream().allMatch(contact ->
                contact.supports && contact.leg.mount.direction().equals(axis));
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
                contact.compression == 0 || contact.compression == contact.leg.mount.travel())) {
            return false;
        }

        var supports = new ArrayList<LandingSuspension.Support>(working);
        var localUp = JOMLConversion.toJOML(axis).negate();
        for (Contact contact : contacts) {
            var mount = contact.leg.mount;
            double mountHeight = JOMLConversion.toJOML(mount.foot()).sub(center).dot(localUp);
            supports.add(new LandingSuspension.Support(contact.arm.dot(up) - mountHeight, mount.travel()));
        }
        double height = LandingSuspension.levelHeight(supports);
        if (!Double.isFinite(height)) {
            return false;
        }
        if (resume) {
            for (int i = 0; i < contacts.size(); i++) {
                var support = supports.get(i);
                if (Math.abs(contacts.get(i).compression - support.compressionAt(height)) > 0.15 * support.travel()) {
                    return false;
                }
            }
            leveling = true;
        }
        boolean adjusted = false;
        for (int i = 0; i < contacts.size(); i++) {
            Leg leg = contacts.get(i).leg;
            double target = supports.get(i).compressionAt(height);
            double change = target - leg.target;
            if (Math.abs(change) > 1.0e-7) {
                leg.target += resume ? change : Math.clamp(change, -LEVEL_RATE * seconds, LEVEL_RATE * seconds);
                adjusted = true;
            }
        }
        return adjusted;
    }

    private record Contact(Leg leg, Vector3dc arm, Vector3dc normal, double compression, boolean supports) {}

    private static final class Leg {
        final ShipLandingLeg mount;
        double target;
        boolean touching;

        Leg(ShipLandingLeg mount) {
            this.mount = mount;
            target = LandingSuspension.restCompression(mount.travel());
        }
    }
}
