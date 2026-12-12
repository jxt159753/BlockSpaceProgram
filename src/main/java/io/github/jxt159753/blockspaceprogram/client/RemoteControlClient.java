package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession.Status;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.util.TriState;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class RemoteControlClient {
    private static boolean sessionActive;

    private RemoteControlClient() {}

    static boolean supported() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && ModList.get().isLoaded("sable") && RemoteControlNetworking.supported(connection);
    }

    public static void receiveAvailability(UUID id, Status status) {
        if (Minecraft.getInstance().screen instanceof OrbitalMapScreen map) {
            map.receiveRemoteControlStatus(id, status);
        }
    }

    public static void receiveSessionState(boolean active) {
        sessionActive = active;
        var player = Minecraft.getInstance().player;
        if (!active && player != null && ModList.get().isLoaded("sable")) {
            SableShipFlight.clearRemoteTracking(player);
        }
    }

    public static boolean active() {
        var player = Minecraft.getInstance().player;
        return player != null && hidesPilot(player);
    }

    private static boolean hidesPilot(Entity player) {
        return AssembledShipEntity.isAtProbeControls(player) || sessionActive && Minecraft.getInstance().player == player;
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        sessionActive = false;
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (hidesPilot(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderName(RenderNameTagEvent event) {
        if (hidesPilot(event.getEntity())) {
            event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (active()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOpenContainer(ScreenEvent.Opening event) {
        if (active() && event.getNewScreen() instanceof AbstractContainerScreen<?>) {
            event.setCanceled(true);
        }
    }
}
