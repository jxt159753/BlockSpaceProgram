package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class FuelTransferClient {
    private static final KeyMapping OPEN = new KeyMapping("key.blockspaceprogram.fuel_transfer",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.blockspaceprogram");

    private FuelTransferClient() {}

    @SubscribeEvent
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    @SubscribeEvent
    public static void open(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (!OPEN.consumeClick() || game.screen != null || game.player == null || game.player.isSpectator()) {
            return;
        }
        var listener = game.getConnection();
        if (game.player.getVehicle() instanceof AssembledShipEntity ship && ship.isFlyingShip()
                && listener != null && FuelTransferNetworking.available(listener)) {
            game.setScreen(new FuelTransferScreen(ship));
        } else {
            game.player.displayClientMessage(Component.translatable("fuel_transfer.blockspaceprogram.unavailable"), true);
        }
    }

    public static void receive(FuelTransferNetworking.Snapshot snapshot) {
        ClientManeuver.receiveFuel(snapshot);
        var current = Minecraft.getInstance().screen;
        if (current instanceof FuelTransferScreen screen && screen.ship().getId() == snapshot.shipId()) {
            screen.update(snapshot.reading());
        } else if (current instanceof OrbitalMapScreen screen) {
            screen.receiveFuel(snapshot);
        }
    }

    static void requestReading(AssembledShipEntity ship) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null && FuelTransferNetworking.available(listener)) {
            PacketDistributor.sendToServer(new FuelTransferNetworking.Request(ship.getId(),
                    FuelTransferNetworking.Action.READ, 0, 0, 0));
        }
    }

    @SubscribeEvent
    public static void outline(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && Minecraft.getInstance().screen instanceof FuelTransferScreen screen && ModList.get().isLoaded("sable")) {
            FuelTransferOutline.render(event, screen);
        }
    }
}
