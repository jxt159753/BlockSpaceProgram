package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.EngineControlNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransferNetworking;
import io.github.jxt159753.blockspaceprogram.assembly.JointNetworking;
import net.neoforged.neoforge.network.PacketDistributor;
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
    private static final KeyMapping[] GROUPS = java.util.stream.IntStream.rangeClosed(1, 4)
            .mapToObj(i -> new KeyMapping("key.blockspaceprogram.joint_group_" + i, InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_UNKNOWN, "key.categories.blockspaceprogram")).toArray(KeyMapping[]::new);
    private static Page lastPage = Page.FUEL;

    private ShipPanelClient() {}

    @SubscribeEvent
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
        for (var mapping : GROUPS) event.register(mapping);
    }

    @SubscribeEvent
    public static void open(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        for (int i = 0; i < GROUPS.length; i++) {
            while (GROUPS[i].consumeClick()) {
                if (game.screen == null && game.player != null && game.player.getVehicle() instanceof AssembledShipEntity ship
                        && canControlJoints(ship)) {
                    PacketDistributor.sendToServer(new JointNetworking.Command(ship.getId(),
                            JointNetworking.Action.TOGGLE_GROUP, i + 1, 0));
                }
            }
        }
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

    static boolean canControlJoints(AssembledShipEntity ship) {
        var game = Minecraft.getInstance();
        return game.player != null && ship.isFlyingShip() && ship.isPilot(game.player)
                && game.getConnection() != null && JointNetworking.available(game.getConnection());
    }

    static void open(AssembledShipEntity ship, Page page) {
        if (page == Page.JOINTS && !canControlJoints(ship)) page = Page.FUEL;
        lastPage = page;
        Minecraft.getInstance().setScreen(switch (page) {
            case FUEL -> new FuelTransferScreen(ship);
            case ENGINES -> new EngineControlScreen(ship);
            case JOINTS -> new JointPanelScreen(ship);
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
