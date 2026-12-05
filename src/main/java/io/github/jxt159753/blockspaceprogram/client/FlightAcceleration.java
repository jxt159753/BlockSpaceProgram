package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalGravity;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class FlightAcceleration {
    private static final VelocityFit VELOCITIES = new VelocityFit();
    @Nullable private static AssembledShipEntity sampledShip;
    @Nullable private static ResourceLocation sampledCenter;
    private static boolean sampledTrajectory;
    private static double latestSeconds = Double.NEGATIVE_INFINITY;
    private static double specificForce = Double.NaN;

    private FlightAcceleration() {}

    static void tick(@Nullable AssembledShipEntity ship) {
        if (ship != sampledShip) {
            sampledShip = ship;
            clearSamples();
        }
        if (ship == null || !(ship.level() instanceof ClientLevel level)) {
            return;
        }
        boolean orbital = level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
        var live = FlightInstrumentSnapshot.liveShip(ship);
        var sample = live == null ? null : live.sample();
        var center = level.dimension().location();
        if (orbital) {
            var view = PlanetSkyClient.orbitalViewIn(level);
            center = view != null && view.reference().isPresent() ? view.reference().orElseThrow().center()
                    : sample == null ? null : sample.center();
        }
        if (center == null) {
            clearSamples();
            return;
        }

        boolean trajectory = sample != null && (orbital || center.equals(sample.center()));
        double seconds = trajectory ? sample.seconds() : SableShipCamera.rendezvousTick(level, 1) / OrbitalSavedData.TICKS_PER_SECOND;
        if (trajectory != sampledTrajectory || !center.equals(sampledCenter) || seconds < latestSeconds || seconds - latestSeconds > 1) {
            // A frame change, rewind or gap makes velocities on the other side incomparable.
            clearSamples();
        }
        if (seconds == latestSeconds) {
            return;
        }

        var frame = ShipAttitudeHud.trackingFrame(level, ship, 1);
        Vector3dc gravity;
        if (orbital) {
            var position = frame.position();
            var body = ClientOrbitalState.system().findBody(center);
            if (body == null || position.lengthSqr() == 0) {
                clearSamples();
                return;
            }
            gravity = OrbitalGravity.acceleration(body.gravitationalParameter(), new Vector3d(position.x, position.y, position.z));
        } else {
            var position = SableShipCamera.shipCenter(ship, 1);
            if (position == null) {
                return;
            }
            var planet = PlanetFlightProperties.clientIn(center);
            gravity = planet == null ? SableShipCamera.dimensionGravity(level) : new Vector3d(0, -planet.gravityAt(position.y), 0);
        }

        sampledTrajectory = trajectory;
        sampledCenter = center;
        latestSeconds = seconds;
        var velocity = frame.velocity();
        VELOCITIES.add(seconds, new Vector3d(velocity.x, velocity.y, velocity.z));
        var acceleration = VELOCITIES.acceleration();
        specificForce = acceleration == null ? Double.NaN : FlightInstrumentReadouts.specificForce(acceleration, gravity);
    }

    static double read(AssembledShipEntity ship) {
        return ship == sampledShip ? specificForce : Double.NaN;
    }

    private static void clearSamples() {
        VELOCITIES.clear();
        latestSeconds = Double.NEGATIVE_INFINITY;
        specificForce = Double.NaN;
    }
}
