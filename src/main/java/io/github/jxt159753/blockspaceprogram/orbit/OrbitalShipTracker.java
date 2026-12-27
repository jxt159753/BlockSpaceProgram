package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.ShipNameNetworking.Name;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Ship conics currently held by one client. */
final class OrbitalShipTracker {
    private Set<UUID> visible = new HashSet<>();
    @Nullable private Interest previous;
    private final Map<UUID, String> storedNames = new HashMap<>();
    private Map<UUID, String> contactNames = Map.of();

    boolean contains(UUID ship) {
        return visible.contains(ship);
    }

    boolean containsContact(UUID ship) {
        return contactNames.containsKey(ship);
    }

    void updateStoredName(UUID id, @Nullable String name, List<Name> updates) {
        if (name == null) {
            storedNames.remove(id); // The existing conic removal also removes the name on the client.
        } else {
            String old = name.isEmpty() ? storedNames.remove(id) : storedNames.put(id, name);
            if (!name.equals(old == null ? "" : old)) {
                updates.add(new Name(id, name));
            }
        }
    }

    List<Name> updateContactNames(Map<UUID, String> names) {
        var updates = new ArrayList<Name>();
        names.forEach((id, name) -> {
            if (!name.equals(contactNames.getOrDefault(id, ""))) {
                updates.add(new Name(id, name));
            }
        });
        contactNames = names;
        return updates;
    }

    void sync(OrbitalSavedData data, Interest interest, Set<UUID> changes, BiConsumer<UUID, OrbitingShip> send) {
        if (!interest.equals(previous)) {
            var next = new HashSet<UUID>();
            for (OrbitingShip ship : data.ships()) {
                if (data.pendingDescent(ship.id()) == null && interest.includes(ship)) {
                    var id = ship.id();
                    next.add(id);
                    if (!visible.contains(id) || changes.contains(id)) {
                        send.accept(id, ship);
                    }
                }
            }
            visible.removeAll(next);
            visible.forEach(id -> send.accept(id, null));
            visible = next;
            previous = interest;
            return;
        }
        for (UUID id : changes) {
            var ship = data.flyingShip(id);
            if (ship != null && interest.includes(ship)) {
                visible.add(id);
                send.accept(id, ship);
            } else if (visible.remove(id)) {
                send.accept(id, null);
            }
        }
    }

    record Interest(UUID player, @Nullable ResourceLocation center, boolean showAll) {
        boolean includes(OrbitingShip ship) {
            return showAll || ship.orbit().center().equals(center) || player.equals(ship.ownerId());
        }
    }
}
