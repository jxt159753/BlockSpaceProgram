package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import net.minecraft.nbt.CompoundTag;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A measured coordinate and a slew-limited motor set point in degrees or metres. */
final class JointMotion {
    private static final double RAMP_SECONDS = 10;
    private final JointPerformance profile;
    private final boolean rotary;
    private double position;
    private double target;
    private double setPoint;
    private double speed;
    private double rpm;
    private double requestedRpm;
    private double ramp;
    private boolean locked;
    // A paused motor keeps requesting power so it can resume without another command.
    private boolean unpowered;

    JointMotion(ShipJoint joint) {
        profile = joint.performance();
        rotary = profile.kind() == JointPerformance.Kind.ROTARY;
        speed = joint.speed();
    }

    double position() {
        return position;
    }

    double target() {
        return target;
    }

    double speed() {
        return speed;
    }

    double rpm() {
        return rpm;
    }

    ShipJoints.Reading reading(int number) {
        return new ShipJoints.Reading(number, position, target, speed, requestedRpm, !unpowered && moving(), locked);
    }

    boolean setSpeed(double value) {
        if (locked || !(value > 0 && value <= profile.maxSpeed())) return false;
        speed = value;
        return true;
    }

    boolean atZero() {
        return rotary ? Math.abs(Math.IEEEremainder(position, 360)) <= 1 : Math.abs(position) <= 0.02;
    }

    boolean moving() {
        return !locked && (requestedRpm != 0 || rpm != 0 || target != setPoint
                || Math.abs(target - position) > (rotary ? 0.1 : 0.001));
    }

    boolean moveTo(double value, double rate) {
        if (locked || !Double.isFinite(value) || value != profile.clampTarget(value)
                || !(rate > 0 && rate <= profile.maxSpeed())) return false;
        stop();
        target = profile.min().isEmpty() ? nearest(value, position) : value;
        speed = rate;
        return true;
    }

    boolean spin(double value) {
        if (locked || !rotary || profile.min().isPresent() || !Double.isFinite(value)
                || Math.abs(value) * 6 > profile.maxSpeed()) return false;
        if (requestedRpm != value) {
            if (rpm == 0) setPoint = target = position;
            requestedRpm = value;
            ramp = RAMP_SECONDS;
        }
        return true;
    }

    boolean stop() {
        if (locked) return false;
        rpm = requestedRpm = ramp = 0;
        target = setPoint = position;
        return true;
    }

    void measure(double actual, boolean damaged) {
        if (!Double.isFinite(actual)) return;
        position = rotary ? nearest(actual, position) : actual;
        if (damaged && !locked) {
            stop();
            locked = true;
        }
    }

    /** Rapier takes an angle in radians, not an absolute winding number. */
    double advance(double seconds) {
        unpowered = seconds == 0 && moving();
        if (unpowered) {
            setPoint = position;
            return units(position);
        }
        if (rpm != 0 || requestedRpm != 0) {
            double previous = rpm;
            double dt = Math.min(seconds, ramp);
            if (dt > 0) {
                rpm += (requestedRpm - rpm) * dt / ramp;
                ramp -= dt;
                if (ramp == 0) rpm = requestedRpm;
            }
            target = setPoint += 6 * ((previous + rpm) * 0.5 * dt + rpm * (seconds - dt));
        } else {
            double step = speed * seconds;
            setPoint += Math.clamp(target - setPoint, -step, step);
        }
        return units(setPoint);
    }

    double units(double value) {
        return rotary ? Math.toRadians(Math.IEEEremainder(value, 360)) : value;
    }

    private static double nearest(double angle, double previous) {
        return previous + Math.IEEEremainder(angle - previous, 360);
    }

    static double twist(Quaterniondc base, Quaterniondc active, Vector3dc axis) {
        var relative = base.difference(active, new Quaterniond());
        double sin = relative.x() * axis.x() + relative.y() * axis.y() + relative.z() * axis.z();
        return Math.toDegrees(2 * Math.atan2(sin, relative.w()));
    }

    static double travel(Quaterniondc base, Vector3dc pivot, Vector3dc end, Vector3dc axis) {
        return end.sub(pivot, new Vector3d()).dot(base.transform(axis, new Vector3d()));
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putDouble("Position", position);
        tag.putDouble("Target", target);
        tag.putDouble("SetPoint", setPoint);
        tag.putDouble("Speed", speed);
        tag.putDouble("Rpm", rpm);
        tag.putDouble("RequestedRpm", requestedRpm);
        tag.putDouble("Ramp", ramp);
        tag.putBoolean("Locked", locked);
        return tag;
    }

    void restore(CompoundTag tag) {
        double p = tag.getDouble("Position");
        double t = tag.getDouble("Target");
        double goal = tag.getDouble("SetPoint");
        double rate = tag.getDouble("Speed");
        double current = tag.getDouble("Rpm");
        double requested = tag.getDouble("RequestedRpm");
        double remaining = tag.getDouble("Ramp");
        if (!Double.isFinite(p) || !Double.isFinite(t) || !Double.isFinite(goal)
                || !(rate > 0 && rate <= profile.maxSpeed()) || !(remaining >= 0 && remaining <= RAMP_SECONDS)
                || !(Math.max(Math.abs(current), Math.abs(requested)) * 6 <= profile.maxSpeed())
                || profile.min().isPresent() && (current != 0 || requested != 0)) return;
        position = p;
        target = profile.clampTarget(t);
        setPoint = profile.clampTarget(goal);
        speed = rate;
        rpm = current;
        requestedRpm = requested;
        ramp = remaining;
        locked = tag.getBoolean("Locked");
    }
}
