package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/** Fired on the server before a player moves or an on-rails ship is restored. */
public final class ShipRemoteControlEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    private final UUID shipId;
    @Nullable private final AssembledShipEntity ship;
    @Nullable private final OrbitingShip orbitingShip;
    @Nullable private Component reason;

    ShipRemoteControlEvent(ServerPlayer player, UUID shipId, @Nullable AssembledShipEntity ship,
            @Nullable OrbitingShip orbitingShip) {
        this.player = player;
        this.shipId = shipId;
        this.ship = ship;
        this.orbitingShip = orbitingShip;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public UUID getShipId() {
        return shipId;
    }

    @Nullable public AssembledShipEntity getShip() {
        return ship;
    }

    @Nullable public OrbitingShip getOrbitingShip() {
        return orbitingShip;
    }

    @Nullable public Component getReason() {
        return reason;
    }

    public void setReason(Component reason) {
        this.reason = reason;
    }
}
