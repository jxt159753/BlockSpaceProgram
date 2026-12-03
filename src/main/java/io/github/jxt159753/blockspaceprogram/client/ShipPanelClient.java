package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.EngineControlNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.client.ShipPanelScreen.Page;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipPanelClient {
    private static final KeyMapping OPEN = new KeyMapping("key.blockspaceprogram.ship_panel",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.blockspaceprogram");
    private static Page lastPage = Page.FUEL;

    private ShipPanelClient() {}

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
                && ModList.get().isLoaded("sable") && listener != null && FuelTransferNetworking.available(listener)
                && EngineControlNetworking.available(listener)) {
            open(ship, lastPage);
        } else {
            game.player.displayClientMessage(ShipPanelScreen.text("unavailable"), true);
        }
    }

    static void open(AssembledShipEntity ship, Page page) {
        lastPage = page;
        Minecraft.getInstance().setScreen(switch (page) {
            case FUEL -> new FuelTransferScreen(ship);
            case ENGINES -> new EngineControlScreen(ship);
        });
    }

    public static void receive(EngineControlNetworking.Snapshot snapshot) {
        if (Minecraft.getInstance().screen instanceof EngineControlScreen screen && screen.ship.getId() == snapshot.shipId()
                && screen.hasCurrentDesign()) {
            screen.update(snapshot);
        }
    }

    @SubscribeEvent
    public static void outline(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && Minecraft.getInstance().screen instanceof ShipPanelScreen screen && ModList.get().isLoaded("sable")) {
            ShipPanelOutline.render(event, screen);
        }
    }
}
