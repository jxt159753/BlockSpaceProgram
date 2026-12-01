package io.github.jxt159753.blockspaceprogram.client;

import java.util.SplittableRandom;
import java.util.UUID;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Client-side motion of one canopy. Positions are in meters and elapsed time is in seconds. */
final class ParachuteAnimation {
    static final double TICKS_PER_SECOND = 20;
    static final double LOW_SPEED = 2;
    static final double MAX_TURN_RATE = Math.toRadians(90);
    static final double MAX_FRAME_TURN = Math.toRadians(10);
    static final double SPREAD_ANGLE = Math.toRadians(14);
    static final double RIM_WAVE = 0.02;
    static final double GROUND_CLOSE_TIME = 2;
    static final double AIR_CLOSE_TIME = 2;
    private static final double WIND_BLEND_TIME = 1;
    private static final double SPRING_FREQUENCY = 2 * Math.PI * 0.4;
    private static final double SPRING_DAMPING = 0.3;
    private static final double SWAY_ANGLE = Math.toRadians(4.5);
    private static final double SWAY_VARIATION = Math.toRadians(1.5);
    private static final double SWAY_PERIOD_MIN = 3.5;
    private static final double SWAY_PERIOD_MAX = 4.5;
    private static final double BREATH_PERIOD_MIN = 1.2;
    private static final double BREATH_PERIOD_MAX = 2;
    private static final double RADIUS_BREATH = 0.03;
    private static final double HEIGHT_BREATH = 0.06;
    private static final double OPEN_OVERSHOOT = 0.08;
    private static final double OPEN_SETTLE_TIME = 0.5;
    private static final double CLOSE_SHRINK_TIME = 0.5;
    private static final double AIR_TUMBLE_RATE = Math.toRadians(80);
    private static final double FULL_HEIGHT = 0.45;
    private static final double SEMI_RADIUS = 0.20;
    private static final double SEMI_RIM_DISTANCE = 0.13;
    private static final double TAU = 2 * Math.PI;
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final Vector3dc EAST = new Vector3d(1, 0, 0);

    private final long seed;
    private final double fullRadius;
    private final double openingTime;
    private final double swayPeriod;
    private final double swayPhase;
    private final double breathPeriod;
    private final double breathPhase;
    private final double fallAngle;
    private final int waves;
    private final Vector3d wind = new Vector3d(UP);
    private final Vector3d springAxis = new Vector3d(UP);
    private final Vector3d angularVelocity = new Vector3d();
    private final Vector3d axis = new Vector3d(UP);
    private final Vector3d side = new Vector3d(EAST);

    private boolean initialized;
    private boolean full;
    private double windWeight;
    private double windSpeed;
    private double elapsed;
    private double phaseTime;
    private double rimPhase;
    private Closing closing;
    private double closedTime;

    ParachuteAnimation(UUID ship, int index, double fullRadius, double openingTime) {
        seed = ship.getMostSignificantBits() ^ Long.rotateLeft(ship.getLeastSignificantBits(), 32)
                ^ (index * 0x9E3779B97F4A7C15L);
        var random = new SplittableRandom(seed);
        this.fullRadius = fullRadius;
        this.openingTime = openingTime;
        swayPeriod = random.nextDouble(SWAY_PERIOD_MIN, SWAY_PERIOD_MAX);
        swayPhase = random.nextDouble(TAU);
        breathPeriod = random.nextDouble(BREATH_PERIOD_MIN, BREATH_PERIOD_MAX);
        breathPhase = random.nextDouble(TAU);
        fallAngle = random.nextDouble(TAU);
        waves = random.nextInt(4, 7);
        rimPhase = random.nextDouble(TAU);
    }

    Frame deploy(Vector3dc anchor, Vector3dc relativeWind, Vector3dc outward, double tether, boolean fullyOpen,
            double progress, double seconds) {
        boolean fasterThanCutoff = relativeWind.lengthSquared() >= LOW_SPEED * LOW_SPEED;
        if (fasterThanCutoff) {
            windSpeed = relativeWind.length();
            wind.set(relativeWind).div(windSpeed);
        }
        if (initialized) {
            windWeight = Math.clamp(windWeight + (fasterThanCutoff ? seconds : -seconds) / WIND_BLEND_TIME, 0, 1);
        } else {
            windWeight = fasterThanCutoff ? 1 : 0;
        }
        Vector3d target = targetDirection(wind, outward, windWeight);
        if (!initialized) {
            springAxis.set(target);
            axis.set(target);
            side.set(perpendicular(axis, EAST));
        }
        advanceSpring(target, seconds);
        elapsed += seconds;
        turn(sway(), initialized ? seconds : MAX_FRAME_TURN / MAX_TURN_RATE);

        double reportedTime = progress * openingTime;
        if (!initialized || closing != null || full != fullyOpen) {
            phaseTime = !initialized && fullyOpen && progress == 1 ? openingTime + OPEN_SETTLE_TIME : reportedTime;
        } else {
            phaseTime = Math.max(reportedTime, phaseTime + seconds);
            if (progress < 1) {
                // Interpolate between server ticks and allow for the quantization of the progress byte.
                phaseTime = Math.min(phaseTime, reportedTime + 1 / TICKS_PER_SECOND + openingTime / 63);
            }
        }
        initialized = true;
        closing = null;
        full = fullyOpen;
        double opening = smooth(phaseTime / openingTime);
        double fullness = full ? opening : 0;
        double extension = full ? 1 : opening;
        double breath = Math.sin(breathPhase + TAU * elapsed / breathPeriod);
        double overshoot = full ? smooth((phaseTime / openingTime - 0.8) / 0.2)
                * (1 - smooth((phaseTime - openingTime) / OPEN_SETTLE_TIME)) : 0;
        double radius = fullRadius * lerp(SEMI_RADIUS, 1, fullness) * extension
                * (1 + fullness * RADIUS_BREATH * (1 - overshoot) * breath + OPEN_OVERSHOOT * overshoot);
        double height = lerp((1 - SEMI_RIM_DISTANCE) * tether + fullRadius * FULL_HEIGHT,
                fullRadius * FULL_HEIGHT, fullness) * extension * (1 + fullness * HEIGHT_BREATH * breath);
        double rimDistance = lerp(SEMI_RIM_DISTANCE, 1, fullness) * tether * extension;
        rimPhase = (rimPhase + seconds * Math.min(5, relativeWind.length() * 0.24)) % TAU;
        return frame(anchor, new Vector3d(anchor).fma(rimDistance, axis), radius, height, fullness, 0);
    }

    boolean isClosing() {
        return closing != null;
    }

    Vector3d landingPoint(Vector3dc anchor) {
        return new Vector3d(anchor).fma(fullRadius, fallDirection());
    }

    void startClosing(Frame from, double shipSpeed, double groundY) {
        boolean landed = shipSpeed < LOW_SPEED && Double.isFinite(groundY);
        closing = new Closing(from, landed ? fallDirection() : new Vector3d(wind), landed, groundY);
        closedTime = 0;
    }

    Frame retract(Vector3dc attachment, double seconds) {
        closedTime += seconds;
        double duration = closing.landed() ? GROUND_CLOSE_TIME : AIR_CLOSE_TIME;
        if (closedTime >= duration) {
            return null;
        }
        var from = closing.from();
        double shrink = 1 - smooth((closedTime - duration + CLOSE_SHRINK_TIME) / CLOSE_SHRINK_TIME);
        if (closing.landed()) {
            double collapse = smooth(closedTime / (duration - CLOSE_SHRINK_TIME));
            double lean = Math.toRadians(5 * collapse + 38 * Math.pow(Math.sin(Math.PI * collapse), 2));
            var tilted = new Vector3d(UP).mul(Math.cos(lean)).fma(Math.sin(lean), closing.direction());
            turn(toward(from.axis(), tilted, collapse), seconds);
            double radius = from.radius() * lerp(1, 0.70, collapse) * shrink;
            double height = lerp(from.height(), from.radius() * 0.025, collapse) * shrink;
            var rim = new Vector3d(from.rim()).lerp(landingPoint(from.anchor()), collapse);
            double aboveGround = 0.08 + radius * Math.sqrt(Math.max(0, 1 - axis.y * axis.y));
            rim.y = lerp(from.rim().y(), closing.groundY() + aboveGround, collapse);
            return frame(new Vector3d(rim).lerp(attachment, shrink), rim, radius, height,
                    lerp(from.fullness(), 1, collapse), collapse);
        }

        double progress = closedTime / duration;
        turn(rotate(from.axis(), from.side(), AIR_TUMBLE_RATE * closedTime), seconds);
        double drift = Math.clamp(windSpeed, 2, 20) * closedTime * (1 - progress * 0.5);
        var rim = new Vector3d(from.rim()).fma(drift, closing.direction());
        double tether = from.rim().distance(from.anchor()) * shrink;
        var attachmentInAir = new Vector3d(rim).fma(-tether, axis);
        return frame(attachmentInAir, rim, from.radius() * shrink, from.height() * shrink, from.fullness(), progress);
    }

    private Frame frame(Vector3dc anchor, Vector3dc rim, double radius, double height, double fullness, double slack) {
        return new Frame(anchor, rim, new Vector3d(axis), new Vector3d(side), radius, height, fullness, slack, rimPhase, waves);
    }

    private Vector3d fallDirection() {
        var horizontal = new Vector3d(wind.x(), 0, wind.z());
        return horizontal.lengthSquared() > 1e-6 ? horizontal.normalize()
                : new Vector3d(Math.cos(fallAngle), 0, Math.sin(fallAngle));
    }

    static Vector3d targetDirection(Vector3dc wind, Vector3dc outward, double windWeight) {
        var target = new Vector3d(wind);
        var radial = outward.fma(-outward.dot(wind), wind, new Vector3d());
        if (radial.lengthSquared() > 1e-8) {
            target.mul(Math.cos(SPREAD_ANGLE)).fma(Math.sin(SPREAD_ANGLE), radial.normalize());
        }
        return toward(UP, target, windWeight);
    }

    private void advanceSpring(Vector3dc target, double seconds) {
        double remaining = Math.min(seconds, MAX_FRAME_TURN / MAX_TURN_RATE);
        while (remaining > 0) {
            double step = Math.min(remaining, 1.0 / 60);
            var error = rotation(springAxis, target);
            angularVelocity.fma(step * SPRING_FREQUENCY * SPRING_FREQUENCY, error)
                    .fma(-step * 2 * SPRING_DAMPING * SPRING_FREQUENCY, angularVelocity)
                    .fma(-angularVelocity.dot(springAxis), springAxis);
            double speed = angularVelocity.length();
            if (speed > 1e-8) {
                double limited = Math.min(speed, MAX_TURN_RATE);
                angularVelocity.mul(limited / speed);
                var spin = angularVelocity.div(limited, new Vector3d());
                springAxis.rotateAxis(limited * step, spin.x, spin.y, spin.z).normalize();
            }
            remaining -= step;
        }
    }

    private Vector3d sway() {
        double time = elapsed / swayPeriod;
        double angle = swayPhase + TAU * time + 0.45 * noise(time * 1.4, seed);
        double amplitude = SWAY_ANGLE + SWAY_VARIATION * noise(time * 1.8, ~seed);
        var tangent = perpendicular(springAxis, side);
        var across = springAxis.cross(tangent, new Vector3d());
        tangent.mul(Math.cos(angle)).fma(Math.sin(angle), across);
        return springAxis.mul(Math.cos(amplitude), new Vector3d()).fma(Math.sin(amplitude), tangent);
    }

    private void turn(Vector3dc target, double seconds) {
        var rotation = rotation(axis, target);
        double angle = rotation.length();
        if (angle > 1e-8) {
            double turn = Math.min(angle, Math.min(MAX_FRAME_TURN, MAX_TURN_RATE * seconds));
            rotation.div(angle);
            axis.rotateAxis(turn, rotation.x, rotation.y, rotation.z).normalize();
            side.rotateAxis(turn, rotation.x, rotation.y, rotation.z).normalize();
        }
    }

    private static Vector3d toward(Vector3dc from, Vector3dc to, double fraction) {
        var rotation = rotation(from, to);
        double angle = rotation.length();
        return angle > 1e-8 ? rotate(from, rotation.div(angle), angle * fraction) : new Vector3d(from);
    }

    private static Vector3d rotate(Vector3dc vector, Vector3dc axis, double angle) {
        return new Vector3d(vector).rotateAxis(angle, axis.x(), axis.y(), axis.z());
    }

    private static Vector3d rotation(Vector3dc from, Vector3dc to) {
        var axis = from.cross(to, new Vector3d());
        double length = axis.length();
        double dot = from.dot(to);
        if (length > 1e-8) {
            return axis.mul(Math.atan2(length, dot) / length);
        }
        return dot < 0 ? perpendicular(from, EAST).mul(Math.PI) : axis;
    }

    static Vector3d perpendicular(Vector3dc axis, Vector3dc reference) {
        var projected = reference.fma(-reference.dot(axis), axis, new Vector3d());
        if (projected.lengthSquared() < 1e-8) {
            axis.cross(Math.abs(axis.y()) > 0.9 ? EAST : UP, projected);
        }
        return projected.normalize();
    }

    private static double noise(double time, long seed) {
        long left = (long) Math.floor(time);
        return lerp(sample(seed + left), sample(seed + left + 1), smooth(time - left));
    }

    private static double sample(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return ((value ^ value >>> 31) >>> 11) * 0x1.0p-52 - 1;
    }

    static double smooth(double fraction) {
        double t = Math.clamp(fraction, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double lerp(double from, double to, double fraction) {
        return Math.fma(to - from, fraction, from);
    }

    record Frame(Vector3dc anchor, Vector3dc rim, Vector3dc axis, Vector3dc side, double radius, double height,
            double fullness, double slack, double rimPhase, int waves) {
        Vector3d center() {
            return new Vector3d(rim).fma(height * 0.5, axis);
        }

        Frame scaledCloth(double scale) {
            var raisedRim = new Vector3d(rim).fma(height * 0.5 * (1 - scale), axis);
            return new Frame(anchor, raisedRim, axis, side, radius * scale, height * scale, fullness, slack, rimPhase, waves);
        }
    }

    private record Closing(Frame from, Vector3dc direction, boolean landed, double groundY) {}
}
