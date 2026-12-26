package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSunlight;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.jetbrains.annotations.Nullable;

final class PlanetSkyProjection {
    static final Vec3 NORTH_POLE = new Vec3(0, 0, 1);
    private static final int DAY_TICKS = 24_000;

    private PlanetSkyProjection() {}

    static int surfaceSeed(String bodyId) {
        // FNV-1a over the ASCII characters in the body identifier.
        int hash = 0x811c9dc5;
        for (int i = 0; i < bodyId.length(); i++) {
            hash = (hash ^ bodyId.charAt(i)) * 0x01000193;
        }
        return hash;
    }

    static float solarAngle(Vec3 sun) {
        float angle = (float) (Math.acos(Mth.clamp(sun.y, -1, 1)) / (2 * Math.PI));
        return sun.x > 0 ? 1 - angle : angle;
    }

    static long vanillaDayTime(long dayTime, Vec3 sun) {
        double angle = solarAngle(sun);
        double phase = angle;
        // Invert DimensionType.timeOfDay for packs that rederive the solar angle from worldTime.
        for (int i = 0; i < 4; i++) {
            double radians = phase * Math.PI;
            double eased = (2 * phase + (1 - Math.cos(radians)) / 2) / 3;
            double slope = (2 + Math.PI / 2 * Math.sin(radians)) / 3;
            phase -= (eased - angle) / slope;
        }
        long ticks = Math.round((phase + 0.25) * DAY_TICKS) % DAY_TICKS;
        return dayTime - Math.floorMod(dayTime, DAY_TICKS) + ticks;
    }

    static @Nullable Observer atCamera(OrbitalSystem system, ResourceLocation dimension, @Nullable OrbitalView region,
            Vec3 eye, double seconds) {
        if (region != null) {
            return inOrbit(system, region, eye, seconds);
        }
        var body = system.bodyInDimension(dimension);
        var properties = PlanetFlightProperties.clientIn(dimension);
        return body == null || properties == null ? null : onSurface(system, body, properties, eye, seconds);
    }

    static Observer onSurface(OrbitalSystem system, CelestialBody body, PlanetFlightProperties properties, Vec3 camera,
                              double seconds) {
        var frame = OrbitalSunlight.surfaceFrame(system, body, properties.seaLevel(), camera, seconds);
        Vec3 center = system.bodyState(body.id(), seconds).position();
        return new Observer(center.add(frame.relativePosition()), frame.east(), frame.up(), frame.south());
    }

    static Observer inOrbit(OrbitalSystem system, OrbitalView view, Vec3 camera, double seconds) {
        Vec3 offset = camera.subtract(view.regionOrigin());
        Vec3 reference = system.absoluteState(view.reference().orElseThrow(), seconds).position();
        // Minecraft's Y-up region coordinates become Z-up in the inertial frame.
        return new Observer(reference.add(OrbitalRegion.toInertial(offset)), new Vec3(1, 0, 0), NORTH_POLE,
                new Vec3(0, -1, 0));
    }

    record OrbitalLighting(Vec3 localSun, Quaternionfc surfaceToOrbit) {}

    static OrbitalLighting orbitalLighting(OrbitalSystem system, OrbitalView view, Vec3 camera, double seconds) {
        var reference = view.reference().orElseThrow();
        Vec3 relative = system.relativeState(reference, seconds).position()
                .add(OrbitalRegion.toInertial(camera.subtract(view.regionOrigin())));
        // Sea level only sets the reported altitude. The local horizon depends on the radial direction.
        var surface = PlanetFrame.atOrbit(system, system.body(reference.center()), 0, relative, seconds);
        var rotation = OrbitalRegion.toInertialRotation().conjugate().mul(surface.dimensionToInertialRotation());
        Vec3 position = system.bodyState(reference.center(), seconds).position().add(relative);
        var light = OrbitalSunlight.at(system, position, seconds);
        return new OrbitalLighting(surface.toDimensionDirection(light.direction()), new Quaternionf(rotation));
    }

    record HandoffCorrection(Vec3 translation, Quaterniond rotation) {
        static HandoffCorrection between(Observer source, Observer target, Quaterniondc sourceToTarget) {
            var rotation = source.toInertial().mul(new Quaterniond(sourceToTarget).conjugate()).mul(target.toInertial().conjugate());
            return new HandoffCorrection(source.position().subtract(target.position()), rotation);
        }

        Observer apply(Observer target, double weight) {
            var turn = new Quaterniond().slerp(rotation, weight);
            return new Observer(target.position().add(translation.scale(weight)), rotate(turn, target.east()),
                    rotate(turn, target.up()), rotate(turn, target.south()));
        }

        private static Vec3 rotate(Quaterniondc rotation, Vec3 axis) {
            var direction = rotation.transform(new Vector3d(axis.x, axis.y, axis.z));
            return new Vec3(direction.x, direction.y, direction.z);
        }
    }

    record Observer(Vec3 position, Vec3 east, Vec3 up, Vec3 south) {
        Quaterniond toInertial() {
            return new Quaterniond().setFromNormalized(new Matrix3d(east.x, east.y, east.z,
                    up.x, up.y, up.z, south.x, south.y, south.z));
        }

        Vec3 toLocal(Vec3 vector) {
            return new Vec3(vector.dot(east), vector.dot(up), vector.dot(south));
        }

        Matrix4f starsToLocal() {
            return new Matrix4f(
                    (float) east.x, (float) up.x, (float) south.x, 0,
                    (float) east.y, (float) up.y, (float) south.y, 0,
                    (float) east.z, (float) up.z, (float) south.z, 0,
                    0, 0, 0, 1);
        }
    }
}
