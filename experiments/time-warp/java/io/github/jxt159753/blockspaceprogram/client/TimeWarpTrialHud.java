package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.orbit.TimeWarpTrial;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class TimeWarpTrialHud {
    private TimeWarpTrialHud() {}

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var game = Minecraft.getInstance();
        var server = game.getSingleplayerServer();
        var status = server == null ? null : TimeWarpTrial.status(server);
        if (status == null || game.options.hideGui) {
            return;
        }
        var actual = Double.isFinite(status.actual()) ? String.format(Locale.ROOT, "%.2f", status.actual()) : "…";
        var text = TimeWarpTrial.message("hud", status.requested(), actual);
        var graphics = event.getGuiGraphics();
        graphics.drawString(game.font, text, 6, 6, 0xFFFFFFFF, true);
    }
}
