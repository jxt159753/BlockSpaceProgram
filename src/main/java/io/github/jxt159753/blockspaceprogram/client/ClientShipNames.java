package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipNames;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

final class ClientShipNames {
    private ClientShipNames() {}

    static ShipNames.Labels visible() {
        var game = Minecraft.getInstance();
        var names = new HashMap<UUID, String>();
        var contacts = OrbitalRegionClient.contacts(game.level);
        if (contacts != null) {
            contacts.ships().forEach(contact -> names.put(contact.id(), OrbitalRegionClient.contactName(contact.id())));
        }
        ClientOrbitalState.ships().keySet().forEach(id -> names.put(id, ClientOrbitalState.shipName(id)));
        ClientRendezvous.addLocalNames(names);
        var live = ClientOrbitalState.liveShip();
        if (live != null && ClientOrbitalState.liveShipLevel() == game.level) {
            UUID id = live.sample().ship();
            var entity = liveEntity(id);
            if (entity != null) {
                names.put(id, ShipNames.customName(entity.getCustomName()));
            } else {
                names.putIfAbsent(id, "");
            }
        }
        return new ShipNames.Labels(names);
    }

    @Nullable
    static AssembledShipEntity liveEntity(UUID id) {
        var game = Minecraft.getInstance();
        if (game.player != null && game.player.getRootVehicle() instanceof AssembledShipEntity ship
                && id.equals(ship.getUUID())) {
            return ship;
        }
        if (game.level != null) {
            for (var entity : game.level.entitiesForRendering()) {
                if (entity instanceof AssembledShipEntity ship && id.equals(ship.getUUID())) {
                    return ship;
                }
            }
        }
        return null;
    }
}
