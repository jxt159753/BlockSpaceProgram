package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/** Posted on the game event bus immediately before a requested ship removal. */
public final class ShipRemoveEvent extends Event implements ICancellableEvent {
    private final UUID shipId;
    @Nullable private final ServerPlayer operator;
    private final Source source;

    ShipRemoveEvent(UUID shipId, @Nullable ServerPlayer operator, Source source) {
        this.shipId = shipId;
        this.operator = operator;
        this.source = source;
    }

    public UUID shipId() {
        return shipId;
    }

    /** Null for console and automatic removals. */
    @Nullable
    public ServerPlayer operator() {
        return operator;
    }

    public Source source() {
        return source;
    }

    public enum Source {
        WRENCH, MAP, COMMAND, OUT_OF_WORLD, STAR
    }
}
