package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class SableCabinMovement {
    private SableCabinMovement() {}

    public static ClientboundPlayerPositionPacket resolveSeatTransfer(LocalPlayer player,
            ClientboundPlayerPositionPacket packet) {
        if (!(player.getVehicle() instanceof AssembledShipEntity ship) || !ship.isFlyingShip()) {
            return packet;
        }
        var plots = SubLevelContainer.getContainer(player.clientLevel);
        var target = BlockPos.containing(packet.getX(), packet.getY(), packet.getZ());
        if (plots == null || !plots.inBounds(target) || plots.inBounds(player.blockPosition())
                || Sable.HELPER.getContaining(player.clientLevel, target) != null) {
            return packet;
        }
        // Docking can move a rider before Sable starts tracking the merged plot. Keep the old
        // world position until the new vehicle positions its passengers at the end of the first ride tick.
        return new ClientboundPlayerPositionPacket(player.getX(), player.getY(), player.getZ(),
                packet.getYRot(), packet.getXRot(), packet.getRelativeArguments(), packet.getId());
    }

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
