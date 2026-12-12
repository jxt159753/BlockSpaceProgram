package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking.RenameResult;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData.ManeuverResult;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class OrbitalMapClient {
    private static final KeyMapping MAP = new KeyMapping("key.blockspaceprogram.orbital_map",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.blockspaceprogram");
    private static final KeyMapping WARP_FASTER = new KeyMapping("key.blockspaceprogram.warp_faster",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PERIOD, "key.categories.blockspaceprogram");
    private static final KeyMapping WARP_SLOWER = new KeyMapping("key.blockspaceprogram.warp_slower",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA, "key.categories.blockspaceprogram");

    private OrbitalMapClient() {}

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(MAP);
        event.register(WARP_FASTER);
        event.register(WARP_SLOWER);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        while (MAP.consumeClick()) {
            if (game.player != null && game.screen == null && ClientOrbitalState.hasClock()) {
                game.setScreen(new OrbitalMapScreen());
            }
        }
        while (WARP_FASTER.consumeClick()) {
            changeWarp(game, true);
        }
        while (WARP_SLOWER.consumeClick()) {
            changeWarp(game, false);
        }
    }

    private static void changeWarp(Minecraft game, boolean faster) {
        var server = game.getSingleplayerServer();
        if (game.screen == null && game.player != null && server != null && !server.isPublished()
                && !OrbitalNetworking.requestWarpShift(game.player.connection, faster)) {
            game.player.connection.sendCommand(faster ? "bsp_warp faster" : "bsp_warp slower");
        }
    }

    static boolean isMapKey(int key, int scanCode) {
        return MAP.matches(key, scanCode);
    }

    static boolean isWarpKey(int key, int scanCode, boolean faster) {
        return (faster ? WARP_FASTER : WARP_SLOWER).matches(key, scanCode);
    }

    public static void receiveResult(UUID id, ManeuverResult result) {
        if (Minecraft.getInstance().screen instanceof OrbitalMapScreen screen) {
            screen.receiveResult(id, result);
        }
    }

    public static void receiveRemoval(UUID id, boolean confirming, Component message) {
        var game = Minecraft.getInstance();
        if (game.player != null) {
            game.player.displayClientMessage(message, true);
        }
        if (game.screen instanceof OrbitalMapScreen screen) {
            screen.receiveRemoval(id, confirming, message);
        }
    }

    public static void receiveRename(UUID id, RenameResult result) {
        var game = Minecraft.getInstance();
        if (game.screen instanceof ShipRenameScreen screen && screen.receive(id, result)) {
            return;
        }
        if (game.player != null) {
            game.player.displayClientMessage(result.message(), true);
        }
    }
}
