package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.TankCavities;
import io.github.jxt159753.blockspaceprogram.part.TankWallProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class TankWallInteraction {
    private TankWallInteraction() {}

    public static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !event.getItemStack().isEmpty()) {
            return;
        }
        ServerLevel level = player.serverLevel();
        var wall = event.getPos();
        if (!level.getBlockState(wall).is(TankWallProperties.WALLS)
                || ModList.get().isLoaded("sable") && SableShipFlight.hasHullAt(level, wall)) {
            return;
        }
        var result = TankCavities.inspect(level, wall, event.getHitVec().getDirection(), ShipServerConfig.MAX_HULL_BLOCKS.get());
        var cavity = result.cavity();
        var leak = result.leak();
        if (cavity != null) {
            player.displayClientMessage(Component.translatable("tank.blockspaceprogram.sealed", cavity.cellCount(), cavity.capacity()), true);
        } else if (leak == null) {
            player.displayClientMessage(Component.translatable("tank.blockspaceprogram.no_cavity"), true);
        } else {
            player.displayClientMessage(Component.translatable("tank.blockspaceprogram.open", leak.toShortString()), true);
            Vec3 marker = Vec3.atCenterOf(leak);
            var side = result.towardWall();
            if (side != null) {
                var beyond = leak.relative(side);
                if (!level.hasChunkAt(beyond) || !level.getBlockState(beyond).isAir()) {
                    side = side.getOpposite();
                }
                marker = marker.relative(side, 0.60);
            }
            level.sendParticles(player, BlockSpaceProgram.TANK_LEAK.get(), false, marker.x, marker.y, marker.z, 1, 0, 0, 0, 0);
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }
}
