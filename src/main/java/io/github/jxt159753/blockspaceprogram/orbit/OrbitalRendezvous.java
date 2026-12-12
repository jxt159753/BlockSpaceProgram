package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.RendezvousTarget;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking.DockingPose;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;

/** Supplies server-side target directions in the pilot's physics axes. */
final class OrbitalRendezvous {
    private OrbitalRendezvous() {}

    @Nullable
    static RendezvousTarget resolve(AssembledShipEntity ship, UUID id) {
        var level = (ServerLevel) ship.level();
        var server = level.getServer();
        var space = server.getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        var regions = OrbitalRegion.get(server);
        var data = OrbitalSavedData.get(server);
        var system = data.system();
        double seconds = data.orbitSeconds();
        var peer = liveShip(space, id);
        if (peer != null && level == space && regions.samePhysicsRegion(ship, peer)) {
            return SableShipFlight.localRendezvous(ship, peer);
        }
        var orbiting = data.flyingShip(id);
        var target = peer != null ? regions.absoluteShipState(peer, data)
                : orbiting == null ? null : system.absoluteState(orbiting.orbit(), seconds);
        if (target == null) {
            return null;
        }
        var motion = ship.activeFlight().motion();
        if (level == space) {
            var own = regions.absoluteShipState(ship, data);
            if (own == null) {
                return null;
            }
            var difference = target.subtract(own);
            return relativeTarget(space, data, id, motion, OrbitalRegion.toLocal(difference.position()),
                    OrbitalRegion.toLocal(difference.velocity()).scale(-1), OrbitalRegion.toInertialRotation().conjugate());
        }

        var body = system.bodyInDimension(level.dimension().location());
        var profile = body == null ? null : PlanetFlightProperties.profile(body.dimension());
        if (profile == null) {
            return null;
        }
        var frame = ShipOrbitHandoff.dimensionFrame(level, system, body, profile.flight().seaLevel(), motion.center(), seconds);
        if (frame == null) {
            return null;
        }
        var difference = target.subtract(system.bodyState(body.id(), seconds).add(frame.toOrbit(motion.velocity())));
        return relativeTarget(space, data, id, motion, frame.toDimensionDirection(difference.position()),
                frame.toDimensionDirection(difference.velocity()).scale(-1), frame.dimensionToInertialRotation().conjugate());
    }

    private static RendezvousTarget relativeTarget(@Nullable ServerLevel space, OrbitalSavedData data, UUID id,
            SableShipFlight.Motion own, Vec3 separation, Vec3 relativeVelocity, Quaterniondc inertialToFrame) {
        var pose = space != null && separation.lengthSqr() <= ShipDocking.READING_RANGE * ShipDocking.READING_RANGE
                ? dockingPose(data, space, id) : null;
        var craft = pose == null ? null : pose.inFrame(own.center().add(separation), own.velocity().subtract(relativeVelocity),
                inertialToFrame, 0);
        return new RendezvousTarget(separation, relativeVelocity, craft);
    }

    @Nullable
    static DockingPose dockingPose(OrbitalSavedData data, ServerLevel space, UUID id) {
        var peer = liveShip(space, id);
        if (peer != null) {
            var craft = peer.activeFlight().dockingCraft();
            return craft.ports().isEmpty() ? null : new DockingPose(data.orbitTicks(), id, craft.piloted(),
                    OrbitalRegion.toInertialRotation().mul(craft.orientation()), OrbitalRegion.toInertial(craft.angularVelocity()),
                    craft.portLayout());
        }
        var ship = data.flyingShip(id);
        var ports = ship == null ? null : data.dockingPorts(space.registryAccess(), ship);
        // Kepler propagation retains the stored attitude. Spin resumes when a rigid body is restored.
        return ports == null ? null : new DockingPose(data.orbitTicks(), id, false, ship.orientation(), Vec3.ZERO, ports);
    }

    @Nullable
    private static AssembledShipEntity liveShip(@Nullable ServerLevel space, UUID id) {
        return space != null && space.getEntity(id) instanceof AssembledShipEntity entity && entity.activeFlight() != null
                ? entity : null;
    }
}
