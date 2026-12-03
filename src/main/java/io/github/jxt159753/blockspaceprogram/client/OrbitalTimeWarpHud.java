package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class OrbitalTimeWarpHud {
    @Nullable private static Component label;

    private OrbitalTimeWarpHud() {}

    public static void receive(int rate, double actual) {
        label = rate <= 1 ? null : Component.translatable("orbit.blockspaceprogram.warp.hud", rate,
                Double.isFinite(actual) ? String.format(Locale.ROOT, "%.2f", actual) : "…");
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        label = null;
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var game = Minecraft.getInstance();
        if (label != null && game.player != null && !game.options.hideGui) {
            event.getGuiGraphics().drawString(game.font, label, 6, 6, 0xFFFFFFFF, true);
        }
    }
}
