package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalNetworking;
import io.github.jxt159753.blockspaceprogram.orbit.PlayerReturnHome;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ReturnHomeClient {
    private static final int BUTTON_WIDTH = 204;
    private static final Component RETURN_HOME = Component.translatable("orbit.blockspaceprogram.return_home");

    private ReturnHomeClient() {}

    @SubscribeEvent
    public static void addButton(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen pause) || !pause.showsPauseMenu()) {
            return;
        }
        var game = Minecraft.getInstance();
        if (!available(game)) {
            return;
        }

        int bottom = event.getListenersList().stream()
                .filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.visible).mapToInt(button -> button.getY() + button.getHeight())
                .max().orElse(0);
        boolean remote = RemoteControlClient.active();
        event.addListener(Button.builder(RETURN_HOME, button -> confirm(game, pause, remote))
                .bounds((pause.width - BUTTON_WIDTH) / 2, bottom + 4, BUTTON_WIDTH, 20).build());
    }

    private static boolean available(Minecraft game) {
        var connection = game.getConnection();
        return game.player != null && game.player.isAlive() && connection != null
                && OrbitalNetworking.supportsReturnHome(connection)
                && (RemoteControlClient.active()
                    || PlayerReturnHome.available(game.player.level().dimension(), ClientOrbitalState.system()));
    }

    private static void confirm(Minecraft game, PauseScreen pause, boolean remote) {
        if (remote) {
            var connection = game.getConnection();
            // A late retry must never be interpreted as an ordinary return to the respawn point.
            if (connection != null && connection.getCommands().getRoot().getChild(RemoteControlSession.RETURN_COMMAND) != null) {
                connection.sendCommand(RemoteControlSession.RETURN_COMMAND);
            } else if (RemoteControlClient.active()) {
                OrbitalNetworking.sendReturnHome();
            }
            game.setScreen(null);
            return;
        }
        game.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed && available(game)) {
                OrbitalNetworking.sendReturnHome();
                game.setScreen(null);
            } else {
                game.setScreen(pause);
            }
        }, Component.translatable("orbit.blockspaceprogram.return_home.confirm"),
                Component.translatable("orbit.blockspaceprogram.return_home.warning"), RETURN_HOME, CommonComponents.GUI_CANCEL));
    }
}
