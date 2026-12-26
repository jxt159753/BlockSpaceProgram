package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/** Posted on the game event bus on the server thread, including for ships without players aboard. */
public final class ShipMilestoneEvent extends Event {
    private final Stage stage;
    private final UUID shipId;
    @Nullable private final UUID ownerId;
    private final ResourceLocation bodyId;

    private ShipMilestoneEvent(Stage stage, UUID shipId, @Nullable UUID ownerId, ResourceLocation bodyId) {
        this.stage = stage;
        this.shipId = shipId;
        this.ownerId = ownerId;
        this.bodyId = bodyId;
    }

    public String stage() {
        return stage.id();
    }

    public UUID shipId() {
        return shipId;
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    public ResourceLocation bodyId() {
        return bodyId;
    }

    public static void post(Stage stage, UUID shipId, @Nullable UUID ownerId, ResourceLocation bodyId) {
        NeoForge.EVENT_BUS.post(new ShipMilestoneEvent(stage, shipId, ownerId, bodyId));
    }

    public static void report(AssembledShipEntity ship, Stage stage, ResourceLocation bodyId, Component caption) {
        AssemblyNetworking.sendFlightCaption(ship, stage.id(), caption);
        post(stage, ship.getUUID(), ship.owner(), bodyId);
    }

    public enum Stage {
        LIFTOFF, MAX_Q, KARMAN_LINE, LEFT_ATMOSPHERE, ORBIT, SOI_ENTER, REENTRY, LANDED,
        RECOVERY_SEPARATE, RECOVERY_RETURN, RECOVERY_COAST, RECOVERY_ENTRY, RECOVERY_LAND, RECOVERY_SETTLE,
        RECOVERY_LANDED, RECOVERY_ABORTED;

        private final String id = name().toLowerCase(Locale.ROOT);

        public String id() {
            return id;
        }

        public MutableComponent caption(Object... args) {
            return Component.translatable("caption.blockspaceprogram." + id, args);
        }

        public MutableComponent captionWithDetails(Object... args) {
            return caption().append(Component.translatable("caption.blockspaceprogram." + id + ".details", args));
        }
    }
}
