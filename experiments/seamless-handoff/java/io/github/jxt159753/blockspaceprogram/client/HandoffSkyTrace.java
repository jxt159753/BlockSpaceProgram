package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment.Preview;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

final class HandoffSkyTrace {
    private HandoffSkyTrace() {}

    static void compare(Preview preview, Camera camera, ClientLevel oldLevel, Vec3 newEye, Quaterniondc newRotation) {
        double seconds = preview.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND;
        var system = ClientOrbitalState.system();
        var source = observe(system, oldLevel.dimension().location(), PlanetSkyClient.orbitalViewIn(oldLevel),
                camera.getPosition(), seconds);
        var view = preview.region().map(region -> new OrbitalView(preview.target(), region.origin(),
                Optional.of(region.reference()))).orElse(null);
        var target = observe(system, preview.target(), view, newEye, seconds);
        if (source == null || target == null) {
            return;
        }
        var oldRotation = new Quaterniond(camera.rotation());
        for (var body : system.bodies()) {
            Vec3 center = system.bodyState(body.id(), seconds).position();
            Vec3 before = center.subtract(source.position());
            Vec3 after = center.subtract(target.position());
            if (before.length() <= body.radius() || after.length() <= body.radius()) {
                continue;
            }
            var first = inCamera(source.toLocal(before.normalize()), oldRotation);
            var next = inCamera(target.toLocal(after.normalize()), newRotation);
            double angle = Math.toDegrees(Math.atan2(first.cross(next, new Vector3d()).length(), first.dot(next)));
            double radiusBefore = Math.asin(body.radius() / before.length());
            double radiusAfter = Math.asin(body.radius() / after.length());
            HandoffExperiment.LOGGER.info(String.format(Locale.ROOT,
                    "handoff314 sky target=%s body=%s orbit_s=%.3f center_deg=%.6f radius_pct=%.6f",
                    preview.target(), body.id(), seconds, angle, 100 * Math.abs(radiusAfter / radiusBefore - 1)));
        }
    }

    private static @Nullable PlanetSkyProjection.Observer observe(OrbitalSystem system, ResourceLocation dimension,
            @Nullable OrbitalView view, Vec3 eye, double seconds) {
        if (view != null) {
            return PlanetSkyProjection.inOrbit(system, view, eye, seconds);
        }
        var planet = PlanetFlightProperties.clientIn(dimension);
        var body = system.findBody(dimension);
        return planet == null || body == null ? null : PlanetSkyProjection.onSurface(system, body, planet, eye, seconds);
    }

    private static Vector3d inCamera(Vec3 direction, Quaterniondc rotation) {
        return rotation.transformInverse(new Vector3d(direction.x, direction.y, direction.z));
    }
}
