package io.github.jxt159753.blockspaceprogram.orbit;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.assembly.ShipServerConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

public final class PlayerReturnHome {
    private PlayerReturnHome() {}

    public static boolean available(ResourceKey<Level> dimension, OrbitalSystem system) {
        return ShipServerConfig.SPEC.isLoaded() && ShipServerConfig.ALLOW_RETURN_HOME.get()
                && (dimension.equals(BlockSpaceProgram.ORBITAL_SPACE)
                    || !dimension.equals(Level.OVERWORLD) && system.bodyInDimension(dimension.location()) != null);
    }

    static void handleRequest(ServerPlayer player) {
        if (RemoteControlSession.active(player)) {
            player.displayClientMessage(RemoteControlSession.text("exit_first", Component.keybind("key.sneak")), true);
            return;
        }
        var origin = player.serverLevel();
        if (!player.isAlive() || player.isChangingDimension()
                || !available(origin.dimension(), OrbitalSavedData.get(origin.getServer()).system())) {
            return;
        }

        var event = NeoForge.EVENT_BUS.post(new PlayerReturnHomeEvent(player));
        if (event.isCanceled()) {
            var reason = event.cancellationReason();
            player.displayClientMessage(reason != null ? reason
                    : Component.translatable("orbit.blockspaceprogram.return_home.denied"), true);
            return;
        }
        if (!player.isAlive() || player.serverLevel() != origin || player.isChangingDimension()) {
            return;
        }

        // The vanilla respawn lookup treats this as a living player, leaving anchor charges intact.
        var destination = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.PLACE_PORTAL_TICKET);
        player.stopRiding();
        if (player.changeDimension(destination) != null) {
            if (ModList.get().isLoaded("sable")) {
                SableShipFlight.clearTracking(player);
            }
            player.resetFallDistance();
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }
}
