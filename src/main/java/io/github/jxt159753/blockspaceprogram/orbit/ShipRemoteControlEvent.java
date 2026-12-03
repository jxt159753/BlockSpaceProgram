package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/** Posted before remote control moves the player or restores an on-rails ship. */
public final class ShipRemoteControlEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    private final UUID shipId;
    @Nullable private final AssembledShipEntity ship;
    @Nullable private final OrbitingShip orbitingShip;
    @Nullable private Component cancellationReason;

    ShipRemoteControlEvent(ServerPlayer player, UUID shipId, @Nullable AssembledShipEntity ship,
            @Nullable OrbitingShip orbitingShip) {
        this.player = player;
        this.shipId = shipId;
        this.ship = ship;
        this.orbitingShip = orbitingShip;
    }

    public ServerPlayer player() {
        return player;
    }

    public UUID shipId() {
        return shipId;
    }

    /** The ship's live entity when it is already in local physics. */
    @Nullable public AssembledShipEntity ship() {
        return ship;
    }

    /** The ship's snapshot when it is being propagated on rails. */
    @Nullable public OrbitingShip orbitingShip() {
        return orbitingShip;
    }

    @Nullable public Component cancellationReason() {
        return cancellationReason;
    }

    /** Sets the action bar message for cancellation. Null restores the default message. */
    public void setCancellationReason(@Nullable Component reason) {
        cancellationReason = reason;
    }
}
