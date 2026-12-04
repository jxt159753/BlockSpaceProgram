package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A live vessel sample in the same inertial frame as orbital contacts. */
public record FlightTrajectory(UUID ship, ResourceLocation center, long orbitTicks, OrbitalState state) {
    // A radial state can acquire a tiny tangential component in the inertial frame.
    private static final double MIN_TANGENTIAL_SPEED = 0.001;

    public double seconds() {
        return orbitTicks / (double) OrbitalSavedData.TICKS_PER_SECOND;
    }

    @Nullable
    static FlightTrajectory sample(ServerPlayer player, OrbitalSavedData data, @Nullable OrbitalRegion region) {
        var ship = player.isAlive() ? SableShipFlight.carriedShip(player) : null;
        if (ship == null) {
            return null;
        }
        var system = data.system();
        double now = data.orbitSeconds();
        var level = player.serverLevel();
        CelestialBody body;
        OrbitalState state;
        if (level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            state = region == null ? null : region.absoluteShipState(ship, data);
            if (state == null) {
                return null;
            }
            body = system.centerAt(state.position(), now);
        } else {
            body = system.bodyInDimension(level.dimension().location());
            var profile = body == null ? null : PlanetFlightProperties.profile(body.dimension());
            if (profile == null) {
                return null;
            }
            var relative = dimensionState(level, system, body, profile.flight().seaLevel(), ship.activeFlight().motion(), now);
            if (relative == null) {
                return null;
            }
            state = system.bodyState(body.id(), now).add(relative);
        }
        return new FlightTrajectory(ship.getUUID(), body.id(), data.orbitTicks(), state);
    }

    @Nullable
    static OrbitalState dimensionState(ServerLevel level, OrbitalSystem system, CelestialBody body, double seaLevel,
            SableShipFlight.Motion motion, double seconds) {
        var frame = ShipOrbitHandoff.dimensionFrame(level, system, body, seaLevel, motion.center(), seconds);
        return frame == null ? null : frame.toOrbit(motion.velocity());
    }

    /** Fits the osculating orbit used for live flight trajectories and orbit milestones. */
    @Nullable
    public static OrbitElements fit(CelestialBody body, OrbitalState state, double seconds) {
        Vec3 position = state.position();
        if (position.cross(state.velocity()).lengthSqr()
                <= position.lengthSqr() * MIN_TANGENTIAL_SPEED * MIN_TANGENTIAL_SPEED) {
            return null;
        }
        try {
            return OrbitElements.fromState(body.gravitationalParameter(), state, seconds);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }
}
