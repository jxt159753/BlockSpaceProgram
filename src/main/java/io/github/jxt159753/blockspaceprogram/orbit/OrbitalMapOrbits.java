package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Burn;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Conic;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Motion;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapForecast.Patch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Adapts the existing orbital propagator to the map's math types. */
public record OrbitalMapOrbits(OrbitalSystem system, Orbit orbit, CelestialBody body) implements Conic<ResourceLocation> {
    public OrbitalMapOrbits(OrbitalSystem system, Orbit orbit) {
        this(system, orbit, system.body(orbit.center()));
    }

    public static OrbitVector vector(Vec3 value) {
        return new OrbitVector(value.x, value.y, value.z);
    }

    public static Vec3 minecraftVector(OrbitVector value) {
        return new Vec3(value.x(), value.y(), value.z());
    }

    public static Motion motion(OrbitalState state) {
        return new Motion(vector(state.position()), vector(state.velocity()));
    }

    @Nullable
    public static Burn maneuver(@Nullable ManeuverNode node) {
        return node == null ? null : new Burn(node.seconds(), vector(node.deltaV()));
    }

    public static ManeuverNode node(Burn burn) {
        return new ManeuverNode(burn.seconds(), minecraftVector(burn.deltaV()));
    }

    public OrbitVector normal() {
        var relative = relative(epoch());
        return relative.position().cross(relative.velocity()).normalize();
    }

    @Override
    public ResourceLocation center() {
        return orbit.center();
    }

    @Override
    public double epoch() {
        return orbit.elements().epochSeconds();
    }

    @Override
    public double period() {
        return orbit.elements().period(body.gravitationalParameter());
    }

    @Override
    public double surfaceRadius() {
        return body.radius();
    }

    @Override
    public double periapsis() {
        return orbit.elements().periapsis();
    }

    @Override
    public double apoapsis() {
        return orbit.elements().apoapsis();
    }

    @Override
    public OrbitVector periapsisAxis() {
        return vector(orbit.elements().periapsisDirection());
    }

    @Override
    public Motion relative(double seconds) {
        return motion(system.relativeState(orbit, seconds));
    }

    @Override
    public Motion absolute(double seconds) {
        return motion(system.absoluteState(orbit, seconds));
    }

    @Override
    public double timeAtAnomaly(double anomaly, double from) {
        return orbit.elements().timeAtTrueAnomaly(body.gravitationalParameter(), anomaly, from);
    }

    @Override
    public double surfaceCrossing(double from, boolean inward) {
        return inward ? orbit.elements().inwardCrossing(body.gravitationalParameter(), body.radius(), from)
                : orbit.elements().outwardCrossing(body.gravitationalParameter(), body.radius(), from);
    }

    @Override
    @Nullable
    public Patch<ResourceLocation> nextPatch(double from, double to) {
        var next = system.nextPatch(orbit, from, to);
        if (next == null) {
            return null;
        }
        var leg = new OrbitalMapOrbits(system, next);
        boolean entry = leg.body.orbit() != null && leg.body.orbit().center().equals(center());
        return new Patch<>(leg.epoch(), entry ? leg.center() : center(), entry, leg);
    }

    @Override
    @Nullable
    public Conic<ResourceLocation> burn(Burn burn) {
        try {
            return new OrbitalMapOrbits(system, node(burn).apply(system, orbit));
        } catch (IllegalArgumentException ignored) {
            // Dragging through zero tangential velocity can briefly leave no conic to preview.
            return null;
        }
    }
}
