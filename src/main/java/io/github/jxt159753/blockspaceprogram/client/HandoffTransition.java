package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class HandoffTransition {
    static final long SHOW_HINT_MS = 5_000;
    static final Component WAITING = Component.translatable("flight.blockspaceprogram.handoff_waiting");
    private static final long LEVEL_CAMERA_MS = 400;
    @Nullable private static HandoffTransition active;

    private final Handoff marker;
    private CameraType view;
    private final Quaternionf desired = new Quaternionf();
    @Nullable private Vec3 offset;
    private final long started = Util.getMillis();
    @Nullable private TextureTarget image;
    private boolean aligned;
    private boolean rendered;
    // Zero while covered, then -1 until the first uncovered world frame starts the blend.
    private long revealed;
    private float roll;
    @Nullable private Vec3 positionCorrection;

    private HandoffTransition(Handoff marker) {
        this.marker = marker;
    }

    private static Vec3 rotate(Quaternionf rotation, Vec3 v) {
        var result = rotation.transform(new Vector3d(v.x, v.y, v.z));
        return new Vec3(result.x, result.y, result.z);
    }

    public static void receive(Handoff marker) {
        LiveShipHandoff.clear();
        clear();
        var game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        if (!ModList.get().isLoaded("sable") || game.level == null || game.player == null
                || game.level.dimension().location().equals(marker.target())) {
            return;
        }
        if (game.screen instanceof OrbitalMapScreen
                || game.screen == null && camera.isInitialized() && camera.getEntity() == game.player) {
            active = new HandoffTransition(marker);
        }
    }

    private void capture(Minecraft game) {
        Camera camera = game.gameRenderer.getMainCamera();
        view = game.options.getCameraType();
        var rotation = SableShipCamera.isShipView(view) ? ShipCameraShake.unshakenRotation(camera) : camera.rotation();
        desired.set(marker.rotation()).mul(rotation);
        for (var entity : game.level.entitiesForRendering()) {
            if (entity instanceof AssembledShipEntity ship && ship.getUUID().equals(marker.ship())) {
                Vec3 anchor = SableShipCamera.handoffAnchor(ship, camera.getPartialTickTime());
                if (anchor != null) {
                    offset = rotate(marker.rotation(), camera.getPosition().subtract(anchor));
                }
                break;
            }
        }
        var main = game.getMainRenderTarget();
        image = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        copyColor(main, image);
    }

    @SubscribeEvent
    public static void register(RegisterDimensionTransitionScreenEvent event) {
        event.registerIncomingEffect(BlockSpaceProgram.ORBITAL_SPACE, (ready, reason) -> screen(true, ready, reason));
        event.registerOutgoingEffect(BlockSpaceProgram.ORBITAL_SPACE, (ready, reason) -> screen(false, ready, reason));
    }

    private static ReceivingLevelScreen screen(boolean enteringOrbit, BooleanSupplier ready, ReceivingLevelScreen.Reason reason) {
        var live = LiveShipHandoff.screen(enteringOrbit, ready, reason);
        if (live != null) {
            return live;
        }
        var transition = active;
        if (transition == null || transition.revealed != 0
                || enteringOrbit != transition.marker.target().equals(BlockSpaceProgram.ORBITAL_SPACE.location())) {
            return new ReceivingLevelScreen(ready, reason);
        }
        var game = Minecraft.getInstance();
        if (game.screen instanceof OrbitalMapScreen) {
            // Minecraft requests a second screen after replacing the level, this time with its readiness supplier.
            if (game.level.dimension().location().equals(transition.marker.target())) {
                clear();
            }
            return new FlightLoading(ready, reason, transition);
        }
        // setLevel forces a GUI-only frame. The subsequent respawn screen receives the real readiness supplier.
        if (transition.image == null) {
            transition.capture(game);
        }
        return new FlightLoading(ready, reason, transition);
    }

    @SubscribeEvent
    public static void keepMapOpen(ScreenEvent.Opening event) {
        if (event.getCurrentScreen() instanceof OrbitalMapScreen && event.getNewScreen() instanceof FlightLoading) {
            event.setCanceled(true);
        }
    }

    private static void copyColor(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.viewWidth, from.viewHeight, 0, 0, to.viewWidth, to.viewHeight,
                GL30.GL_COLOR_BUFFER_BIT, GL30.GL_NEAREST);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }

    @Nullable
    private AssembledShipEntity destination(Minecraft game) {
        if (game.level == null || !game.level.dimension().location().equals(marker.target())
                || !(game.level.getEntity(marker.entityId()) instanceof AssembledShipEntity ship)
                || !ship.getUUID().equals(marker.ship()) || ship.design() == null) {
            return null;
        }
        return ship;
    }

    static float orient(ViewportEvent.ComputeCameraAngles event, Minecraft game) {
        var transition = active;
        if (transition == null || transition.image == null && transition.revealed == 0) {
            return 1;
        }
        if (transition.revealed <= 0) {
            var ship = transition.destination(game);
            if (ship == null || game.options.getCameraType() != transition.view
                    || !SableShipCamera.handoffReady(game, ship, transition.marker.seated())) {
                return 0;
            }
            if (SableShipCamera.isShipView(transition.view)) {
                SableShipCamera.restoreOrbit(event, transition.desired, game);
            } else {
                transition.alignPlayer(event, game);
            }
            transition.aligned = true;
            transition.positionCorrection = null;
        }
        // The capture includes the old shake roll. Fade it out with the orientation correction.
        float oldViewWeight = transition.correctionWeight();
        event.setRoll(event.getRoll() + transition.roll * oldViewWeight);
        return 1 - oldViewWeight;
    }

    private void alignPlayer(ViewportEvent.ComputeCameraAngles event, Minecraft game) {
        var angles = HandoffCameraAngles.resolve(desired, SableShipCamera.inheritedRotation(event.getCamera()),
                view.isMirrored(), event.getYaw());
        float yaw = event.getYaw() + Mth.wrapDegrees(angles.yaw() - event.getYaw());
        var player = game.player;
        player.yRotO = yaw;
        // A mounted LocalPlayer interpolates LivingEntity's head yaw when setting up the camera.
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.xRotO = angles.pitch();
        player.setYRot(yaw);
        player.setXRot(angles.pitch());
        event.setYaw(yaw);
        event.setPitch(angles.pitch());
        roll = Mth.wrapDegrees(angles.roll() - event.getRoll());
    }

    @Nullable
    public static Vec3 cameraPosition(Camera camera) {
        var t = active;
        var game = Minecraft.getInstance();
        if (t == null || !t.aligned || t.offset == null || game.gameRenderer.getMainCamera() != camera) {
            return null;
        }
        if (t.positionCorrection == null) {
            var ship = t.destination(game);
            Vec3 anchor = ship == null ? null : SableShipCamera.handoffAnchor(ship, camera.getPartialTickTime());
            if (anchor == null) {
                return null;
            }
            t.positionCorrection = anchor.add(t.offset).subtract(camera.getPosition());
        }
        return camera.getPosition().add(t.positionCorrection.scale(t.correctionWeight()));
    }

    private float correctionWeight() {
        double elapsed = revealed <= 0 ? 0 : (Util.getMillis() - revealed) / (double) LEVEL_CAMERA_MS;
        return (float) (1 - Mth.smoothstep(Mth.clamp(elapsed, 0, 1)));
    }

    @SubscribeEvent
    public static void afterWorld(RenderLevelStageEvent event) {
        var t = active;
        if (t == null || !t.aligned || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        if (t.revealed == -1) {
            t.revealed = Util.getMillis();
        }
        ClientLevel level = Minecraft.getInstance().level;
        t.rendered = level != null && level.dimension().location().equals(t.marker.target())
                && (!level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)
                        || PlanetSkyClient.orbitalViewIn(level) != null && ClientOrbitalState.hasClock());
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        var t = active;
        if (t == null) {
            return;
        }
        var game = Minecraft.getInstance();
        if (t.revealed != 0) {
            if ((t.revealed > 0 && Util.getMillis() - t.revealed >= LEVEL_CAMERA_MS) || game.options.getCameraType() != t.view
                    || t.destination(game) == null) {
                clear();
            }
        } else if (t.image == null ? Util.getMillis() - t.started > 5_000 : !(game.screen instanceof FlightLoading)) {
            clear();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    static void clear() {
        if (active != null) {
            active.releaseImage();
            active = null;
        }
    }

    private void releaseImage() {
        if (image != null) {
            image.destroyBuffers();
            image = null;
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        }
    }

    private static final class FlightLoading extends ReceivingLevelScreen {
        private final HandoffTransition transition;

        FlightLoading(BooleanSupplier ready, Reason reason, HandoffTransition transition) {
            super(() -> ready.getAsBoolean() && (active != transition || transition.rendered), reason);
            this.transition = transition;
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            renderBackground(graphics, mouseX, mouseY, partialTick);
            if (Util.getMillis() - transition.started >= SHOW_HINT_MS) {
                graphics.drawString(font, WAITING, 8, 8, 0xFFFFFF);
            }
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (transition.image == null) {
                super.renderBackground(graphics, mouseX, mouseY, partialTick);
            } else {
                graphics.flush();
                copyColor(transition.image, minecraft.getMainRenderTarget());
            }
        }

        @Override
        public void onClose() {
            if (active == transition && transition.rendered) {
                transition.releaseImage();
                transition.revealed = -1;
            } else if (active == transition) {
                clear();
            }
            super.onClose();
        }
    }
}
