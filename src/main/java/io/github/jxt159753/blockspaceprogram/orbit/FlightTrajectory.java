package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** A live vessel sample in the same inertial frame as orbital contacts. */
public record FlightTrajectory(UUID ship, ResourceLocation center, long orbitTicks, OrbitalState state) {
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
            body = system.findBody(level.dimension().location());
            var profile = body == null ? null : PlanetFlightProperties.profile(body.id());
            if (profile == null) {
                return null;
            }
            var motion = ship.activeFlight().motion();
            var frame = ShipOrbitHandoff.dimensionFrame(level, system, body, profile.flight().seaLevel(),
                    motion.center(), now);
            if (frame == null) {
                return null;
            }
            state = system.bodyState(body.id(), now).add(frame.toOrbit(motion.velocity()));
        }
        return new FlightTrajectory(ship.getUUID(), body.id(), data.orbitTicks(), state);
    }
}
