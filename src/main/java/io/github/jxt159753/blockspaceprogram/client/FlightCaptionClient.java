package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.math.Axis;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.ArrayDeque;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class FlightCaptionClient {
    private static final int FADE_IN = 250;
    private static final int HOLD = 3_000;
    private static final int FADE_OUT = 750;
    private static final int INTERRUPT_FADE = 250;
    private static final int QUEUE_LIMIT = 3;
    private static final ArrayDeque<Component> WAITING = new ArrayDeque<>();
    @Nullable private static Display current;
    private static long pausedAt = -1;
    private static long pauseDuration;

    private FlightCaptionClient() {}

    public static void receive(Component caption) {
        if (!ShipClientConfig.CAPTIONS_ENABLED.getAsBoolean()) {
            return;
        }
        long now = time();
        advance(now);
        if (current == null) {
            current = new Display(caption, now);
        } else {
            if (WAITING.size() == QUEUE_LIMIT) {
                WAITING.removeFirst();
            }
            WAITING.addLast(caption);
            current.interrupt(now);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (ShipClientConfig.CAPTIONS_ENABLED.getAsBoolean()) {
            advance(time());
        } else {
            clear();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var game = Minecraft.getInstance();
        if ((game.screen == null || LiveShipHandoff.transparent(game.screen)) && !game.options.hideGui) {
            render(event.getGuiGraphics());
        }
    }

    static void render(GuiGraphics graphics) {
        if (current == null || !ShipClientConfig.CAPTIONS_ENABLED.getAsBoolean()) {
            return;
        }
        long now = time();
        advance(now);
        if (current == null) {
            return;
        }
        int alpha = Math.round(current.opacity(now) * 255);
        if (alpha < 4) {
            return;
        }
        var font = Minecraft.getInstance().font;
        var caption = current.caption;
        // The title is the root translation; the optional first sibling is the reading.
        var title = caption.plainCopy();
        var details = caption.getSiblings().isEmpty() ? null : caption.getSiblings().getFirst();
        int center = graphics.guiWidth() / 2;
        int titleY = Math.round(graphics.guiHeight() * 0.28F) - font.lineHeight;
        int detailsY = titleY + 2 * font.lineHeight + 3;
        int bottom = details == null ? titleY + 2 * font.lineHeight : detailsY + font.lineHeight;
        int textHalfWidth = Math.max(font.width(title), details == null ? 0 : (font.width(details) + 1) / 2);
        int halfWidth = Math.min(center, textHalfWidth + 32);

        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 100);
        drawBand(graphics, center, titleY - 3, halfWidth, bottom - titleY + 6, Math.round(alpha * 0.4F) << 24);
        pose.pushPose();
        pose.translate(center, titleY, 0);
        pose.scale(2, 2, 1);
        graphics.drawCenteredString(font, title, 0, 0, (alpha << 24) | 0xFFFFFF);
        pose.popPose();
        if (details != null) {
            graphics.drawCenteredString(font, details, center, detailsY, (alpha << 24) | 0xCCCCCC);
        }
        pose.popPose();
    }

    private static void drawBand(GuiGraphics graphics, int center, int top, int halfWidth, int height, int black) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(center, top, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-90));
        // GuiGraphics interpolates along Y. The rotation aligns the gradient with the screen's X axis.
        graphics.fillGradient(-height, -halfWidth, 0, 0, 0, black);
        graphics.fillGradient(-height, 0, 0, halfWidth, black, 0);
        pose.popPose();
    }

    private static void advance(long now) {
        if (current != null && current.finished(now)) {
            var next = WAITING.pollFirst();
            current = next == null ? null : new Display(next, now);
        }
    }

    private static void clear() {
        current = null;
        WAITING.clear();
        pausedAt = -1;
        pauseDuration = 0;
    }

    static void pauseForHandoff() {
        pausedAt = Util.getMillis();
    }

    static void resumeAfterHandoff() {
        if (pausedAt >= 0) {
            pauseDuration += Util.getMillis() - pausedAt;
            pausedAt = -1;
        }
    }

    private static long time() {
        return (pausedAt >= 0 ? pausedAt : Util.getMillis()) - pauseDuration;
    }

    private static final class Display {
        private final Component caption;
        private final long start;
        private long interruptedAt = -1;
        private float interruptOpacity;

        private Display(Component caption, long start) {
            this.caption = caption;
            this.start = start;
        }

        private void interrupt(long now) {
            if (interruptedAt < 0) {
                interruptOpacity = opacity(now);
                interruptedAt = now;
            }
        }

        private boolean finished(long now) {
            return now - start >= FADE_IN + HOLD + FADE_OUT
                    || (interruptedAt >= 0 && now - interruptedAt >= INTERRUPT_FADE);
        }

        private float opacity(long now) {
            long age = now - start;
            float normal = Math.clamp(Math.min(age / (float) FADE_IN, (FADE_IN + HOLD + FADE_OUT - age) / (float) FADE_OUT),
                    0, 1);
            return interruptedAt < 0 ? normal
                    : Math.min(normal, interruptOpacity * Math.max(0, 1 - (now - interruptedAt) / (float) INTERRUPT_FADE));
        }
    }
}
