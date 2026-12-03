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

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class OrbitalTimeWarpHud {
    private static final String HUD = "orbit.blockspaceprogram.warp.hud";
    private static int rate = 1;
    private static Component label = Component.translatable(HUD, 1, "…");
    private static Component compactLabel = Component.translatable(HUD + "_compact", 1, "…");

    private OrbitalTimeWarpHud() {}

    public static void receive(int rate, double actual) {
        OrbitalTimeWarpHud.rate = rate;
        String measured = Double.isFinite(actual) ? String.format(Locale.ROOT, "%.2f", actual) : "…";
        label = Component.translatable(HUD, rate, measured);
        compactLabel = Component.translatable(HUD + "_compact", rate, measured);
    }

    static int rate() {
        return rate;
    }

    static Component label() {
        return label;
    }

    static Component compactLabel() {
        return compactLabel;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        receive(1, Double.NaN);
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var game = Minecraft.getInstance();
        if (rate > 1 && game.player != null && !game.options.hideGui) {
            event.getGuiGraphics().drawString(game.font, label(), 6, 6, 0xFFFFFFFF, true);
        }
    }
}
