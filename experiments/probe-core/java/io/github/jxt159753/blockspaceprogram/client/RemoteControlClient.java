package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlNetworking.Request;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class RemoteControlClient {
    private static WeakReference<Screen> screen = new WeakReference<>(null);
    @Nullable private static UUID selection;
    private static boolean available;

    private RemoteControlClient() {}

    public static boolean connected() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && ModList.get().isLoaded("sable")
                && NetworkRegistry.hasChannel(connection, Request.TYPE.id());
    }

    public static void query(Screen map, @Nullable UUID id) {
        if (screen.get() != map || !Objects.equals(selection, id)) {
            available = false;
            screen = new WeakReference<>(map);
            selection = id;
        }
        if (id != null && connected()) {
            PacketDistributor.sendToServer(new Request(id, false));
        }
    }

    public static void receive(UUID id, boolean allowed) {
        if (screen.get() == Minecraft.getInstance().screen && id.equals(selection)) {
            available = allowed;
        }
    }

    public static boolean available(Screen map, @Nullable UUID id) {
        return connected() && screen.get() == map && Objects.equals(selection, id) && available;
    }

    public static void start(Screen map, @Nullable UUID id) {
        if (id != null && available(map, id)) {
            PacketDistributor.sendToServer(new Request(id, true));
            map.onClose();
        }
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        var player = event.getEntity();
        if (player.getVehicle() instanceof AssembledShipEntity ship && ship.isRemotePilot(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.getVehicle() instanceof AssembledShipEntity ship && ship.isRemotePilot(player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }
}
