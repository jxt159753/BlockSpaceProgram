package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** Exercise the actual physical-to-rails save path and restore the edited snapshot in a different dimension. */
public final class EditHandoff {
    private EditHandoff() {}

    public static void store(ServerLevel level, AssembledShipEntity ship) {
        var data = OrbitalSavedData.get(level.getServer());
        var orbit = new Orbit(OrbitalSystem.MOTHER_PLANET, new OrbitElements(70_000, 0, 0, 0, 0, 0, data.orbitSeconds()));
        if (ship.level().dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            ShipOrbitHandoff.storeFlight(data, ship, ship.activeFlight().motion(), orbit, new Quaterniond());
        } else {
            ShipOrbitHandoff.placeInOrbit(level, ship.getUUID(), orbit);
        }
        if (data.ship(ship.getUUID()) == null) throw new IllegalStateException("No saved orbital snapshot");
    }

    private static OrbitingShip fixture(ServerLevel level, UUID owner) {
        var data = OrbitalSavedData.get(level.getServer());
        var matches = data.ships().stream().filter(ship -> owner.equals(ship.ownerId())).toList();
        if (matches.size() != 1) throw new IllegalStateException("Expected one test flight, found " + matches.size());
        return matches.getFirst();
    }

    public static AssembledShipEntity toMoon(ServerLevel level, UUID owner) {
        var moon = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, OrbitalSystem.MOON));
        if (moon == null) throw new IllegalStateException("No lunar dimension");
        var snapshot = fixture(level, owner);
        ShipOrbitHandoff.placeInDimension(moon, snapshot.id(), new Vec3(8, 150, 8), Vec3.ZERO);
        if (!(moon.getEntity(snapshot.id()) instanceof AssembledShipEntity ship)) {
            throw new IllegalStateException("No lunar flight " + snapshot.id());
        }
        return ship;
    }

    public static AssembledShipEntity restore(ServerLevel level, UUID owner) {
        var data = OrbitalSavedData.get(level.getServer());
        var snapshot = fixture(level, owner);
        var space = level.getServer().getLevel(BlockSpaceProgram.ORBITAL_SPACE);
        if (space == null) throw new IllegalStateException("No orbital dimension");
        var motion = new Motion(new Vec3(6, 80, 6), new Vec3(0.4, 0, 0), new Quaterniond().rotateY(1.1),
                new Vec3(0, 0.04, 0));
        var entity = ShipOrbitHandoff.restoreFlight(data, space, snapshot, motion, new Quaterniond(), false);
        if (entity == null) throw new IllegalStateException("Cannot restore " + snapshot.id());
        data.remove(snapshot.id());
        return entity;
    }
}
