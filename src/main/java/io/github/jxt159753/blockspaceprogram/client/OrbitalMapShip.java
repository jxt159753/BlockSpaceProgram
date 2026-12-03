package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.VacuumPropulsion;
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.FlightTrajectory;
import io.github.jxt159753.blockspaceprogram.orbit.ManeuverNode;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalShipView;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

record OrbitalMapShip(ResourceLocation center, @Nullable OrbitalShipView view, @Nullable FlightTrajectory sample,
                      @Nullable FlightStatus status) {
    private static final double STATIONARY_SPEED = 0.5;

    static OrbitalMapShip stored(OrbitalShipView view) {
        return new OrbitalMapShip(view.orbit().center(), view, null, null);
    }

    static OrbitalMapShip live(OrbitalSystem system, CelestialBody body, FlightTrajectory sample) {
        double seconds = sample.seconds();
        var relative = sample.state().subtract(system.bodyState(body.id(), seconds));
        var surface = PlanetFrame.surfaceVelocity(system, body, relative.position(), seconds);
        var elements = FlightTrajectory.fit(body, relative, seconds);
        if (relative.velocity().distanceToSqr(surface) < STATIONARY_SPEED * STATIONARY_SPEED
                && (elements == null || elements.periapsis() < body.radius())) {
            // Surface rotation alone can give a parked ship a conic through the body.
            return new OrbitalMapShip(body.id(), null, sample, FlightStatus.LANDED);
        }
        if (elements == null) {
            return new OrbitalMapShip(body.id(), null, sample, FlightStatus.RADIAL);
        }
        var view = new OrbitalShipView(new Orbit(body.id(), elements), Optional.empty(), Optional.empty());
        return new OrbitalMapShip(body.id(), view, sample, null);
    }

    boolean isLive() {
        return sample != null;
    }

    @Nullable
    Orbit orbit() {
        return view == null ? null : view.orbit();
    }

    @Nullable
    Apsides apsides(double radius) {
        var orbit = orbit();
        if (orbit == null) {
            return null;
        }
        var elements = orbit.elements();
        double periapsis = elements.periapsis() - radius;
        return new Apsides(elements.apoapsis() - radius, !isLive() || periapsis >= 0 ? periapsis : Double.NaN);
    }

    Optional<ManeuverNode> maneuver() {
        return view == null ? Optional.empty() : view.maneuver();
    }

    Optional<VacuumPropulsion> propulsion() {
        return view == null ? Optional.empty() : view.propulsion();
    }

    Vec3 position(OrbitalSystem system, double now) {
        if (sample == null) {
            return system.absoluteState(view.orbit(), now).position();
        }
        double elapsed = Math.clamp(now - sample.seconds(), 0, 0.25);
        return sample.state().position().add(sample.state().velocity().scale(elapsed));
    }

    enum FlightStatus { LANDED, RADIAL }

    record Apsides(double apoapsis, double periapsis) {}
}
