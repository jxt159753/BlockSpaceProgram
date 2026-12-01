package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.assembly.SeatBodyYaw;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class SeatedPlayerRotation {
    @Nullable private static Handoff handoff;
    private static final Map<UUID, Float> previousBodyYaw = new HashMap<>();

    private SeatedPlayerRotation() {}

    public static void captureHandoff(Handoff marker) {
        clear();
        var level = Minecraft.getInstance().level;
        if (level == null || level.dimension().location().equals(marker.target())) {
            return;
        }
        handoff = marker;
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof AssembledShipEntity ship && ship.getUUID().equals(marker.ship())) {
                for (var passenger : ship.getPassengers()) {
                    if (passenger instanceof Player player && ship.seatForward(player) == null) {
                        previousBodyYaw.put(player.getUUID(), player.yBodyRot);
                    }
                }
                break;
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderPlayerEvent.Pre event) {
        var player = event.getEntity();
        if (!(player.getVehicle() instanceof AssembledShipEntity ship)) {
            return;
        }
        var forward = ship.seatForward(player);
        if (forward != null) {
            // The head can be interpolating or have just been aligned by the handoff camera.
            float head = Mth.rotLerp(event.getPartialTick(), player.yHeadRotO, player.getYHeadRot());
            player.setYBodyRot(SeatBodyYaw.resolve(forward.toYRot(), head));
        } else if (isDestination(ship) && !(Minecraft.getInstance().screen instanceof ReceivingLevelScreen)) {
            var yaw = previousBodyYaw.remove(player.getUUID());
            if (yaw == null) {
                return;
            }
            // Both mounts use ship-local yaw. The same offset is valid in the destination plot.
            player.setYBodyRot(yaw);
        } else {
            return;
        }
        player.yBodyRotO = player.yBodyRot;
    }

    public static boolean sendingUnalignedYaw(LocalPlayer player) {
        // Sable remounts the local player while the destination view is still being resolved.
        // Keep the server's last ship-local yaw until the destination view is visible.
        return handoff != null && handoff.seated() && Minecraft.getInstance().screen instanceof ReceivingLevelScreen
                && player.getVehicle() instanceof AssembledShipEntity ship && isDestination(ship);
    }

    private static boolean isDestination(AssembledShipEntity ship) {
        return handoff != null && ship.level().dimension().location().equals(handoff.target())
                && ship.getId() == handoff.entityId() && ship.getUUID().equals(handoff.ship());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        handoff = null;
        previousBodyYaw.clear();
    }
}
