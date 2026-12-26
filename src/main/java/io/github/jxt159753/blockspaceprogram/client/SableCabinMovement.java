package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

final class SableCabinMovement {
    private SableCabinMovement() {}

    static void afterTravel(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || !player.isAlive() || player.isPassenger()
                || player.isSpectator() || player.getAbilities().flying || player.isFallFlying()) {
            return;
        }
        var movement = (EntityMovementExtension) player;
        if (movement.sable$getTrackingSubLevel() != null) {
            return;
        }
        var collision = movement.sable$getCollisionInfo();
        if (collision == null || collision.trackingSubLevel != null
                || !(collision.preTrackingSubLevel instanceof ClientSubLevel plot)
                || plot.isRemoved() || !plot.isFinalized() || plot.getLevel() != player.level()) {
            return;
        }

        // Sable has applied the plot displacement, but can drop tracking when a jump
        // clears its block search. Keep this move in plot coordinates before sendPosition.
        var ship = SableShipRendering.shipInPlot(player.clientLevel, plot);
        if (ship != null && ship.isInsideCabin(plot.logicalPose().transformPositionInverse(player.position()))) {
            movement.sable$setTrackingSubLevel(plot);
        }
    }
}
