package io.github.jxt159753.blockspaceprogram.orbit;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/** Posted on the game event bus before a return-home request dismounts or moves the player. */
public final class PlayerReturnHomeEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    @Nullable private Component cancellationReason;

    PlayerReturnHomeEvent(ServerPlayer player) {
        this.player = player;
    }

    public ServerPlayer player() {
        return player;
    }

    @Nullable
    public Component cancellationReason() {
        return cancellationReason;
    }

    /** Sets the action bar message to show if the event is cancelled. Null restores the default message. */
    public void setCancellationReason(@Nullable Component reason) {
        cancellationReason = reason;
    }
}
