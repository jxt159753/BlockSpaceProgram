package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment.Preview;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffMotion;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin.FlightSoundAccess;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin.PreviewCameraAccess;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin.SoundEngineAccess;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin.SoundManagerAccess;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class LiveHandoff {
    private static final double MATCH_SECONDS = 0.15;
    private static final double CAMERA_SECONDS = 0.4;
    private static final long TRIAL_HOLD_NS = Boolean.getBoolean("bsp.handoff.fixture")
            ? Long.getLong("bsp.handoff.holdMillis", 0) * 1_000_000 : 0;
    private static @Nullable Preview pending;
    private static @Nullable LiveHandoff active;
    private static final Map<AssembledShipEntity, PlumePhase> plumePhases = new WeakHashMap<>();

    private final Preview preview;
    private final Handoff marker;
    private final ResourceLocation sourceDimension;
    private final ShipDesign design;
    private final BitSet damaged;
    private final int[] lights;
    private final int hullLight;
    private final int sourceTicks;
    private final int plumeId;
    private final int plumeStartTick;
    private final float sourceDensity;
    private final List<SynchedEntityData.DataValue<?>> effectData;
    private final CameraType cameraType;
    private final Vec3 cameraOffset;
    private final Quaterniond cameraRotation;
    private final long started = System.nanoTime();
    private @Nullable AssembledShipEntity proxy;
    private @Nullable FlightSoundsAccess loops;
    private @Nullable Pose drawn;
    private long matchingAt;
    private long switchedAt;
    private long cameraBlendAt;
    private Vec3 positionCorrection = Vec3.ZERO;
    private final Quaternionf rotationCorrection = new Quaternionf();
    private double yaw;
    private double pitch;

    private LiveHandoff(Preview preview, Handoff marker, AssembledShipEntity source, Camera camera, Vec3 oldAnchor,
            Minecraft game) {
        this.preview = preview;
        this.marker = marker;
        sourceDimension = source.level().dimension().location();
        design = source.design();
        damaged = source.damagedParts();
        hullLight = LevelRenderer.getLightColor(source.level(), BlockPos.containing(oldAnchor));
        lights = design.nodes().stream().mapToInt(node -> node.part() == null ? hullLight
                : SableShipRendering.partLight(source, node, camera.getPartialTickTime(), hullLight)).toArray();
        sourceTicks = source.tickCount;
        plumeId = plumeId(source, source.getId());
        plumeStartTick = plumeTick(source, sourceTicks);
        sourceDensity = source.relativeAirDensity();
        effectData = source.getEntityData().getNonDefaultValues();
        cameraType = game.options.getCameraType();
        var frameRotation = new Quaterniond(marker.rotation());
        cameraOffset = rotate(frameRotation, camera.getPosition().subtract(oldAnchor));
        cameraRotation = frameRotation.mul(new Quaterniond(camera.rotation()));
        HandoffSkyTrace.compare(preview, camera, game.level, preview.anchor().add(cameraOffset), cameraRotation);
        loops = (FlightSoundsAccess) FlightSoundAccess.bsp$flights().remove(source);
    }

    public static void receive(Preview preview) {
        if (HandoffExperiment.LIVE) {
            pending = preview;
        }
    }

    public static boolean begin(Handoff marker) {
        var game = Minecraft.getInstance();
        if (active != null && game.level != null && !game.level.dimension().location().equals(marker.target())) {
            clear();
        }
        var sample = pending;
        pending = null;
        if (sample == null || !sample.ship().equals(marker.ship()) || !sample.target().equals(marker.target())
                || game.level == null || game.player == null || game.screen != null && !(game.screen instanceof Loading)
                || !ModList.get().isLoaded("sable")) {
            if (active != null && game.level != null && marker.target().equals(active.sourceDimension)
                    && marker.ship().equals(active.marker.ship())) {
                clear();
            }
            return false;
        }
        var camera = game.gameRenderer.getMainCamera();
        if (!camera.isInitialized() || camera.getEntity() != game.player) {
            return false;
        }
        for (var entity : game.level.entitiesForRendering()) {
            if (entity instanceof AssembledShipEntity ship && ship.getUUID().equals(marker.ship()) && ship.design() != null) {
                var anchor = SableShipCamera.handoffAnchor(ship, camera.getPartialTickTime());
                if (anchor != null) {
                    HandoffTransition.clear();
                    active = new LiveHandoff(sample, marker, ship, camera, anchor, game);
                    HandoffClientTrace.note("preview_received");
                    return true;
                }
            }
        }
        return false;
    }

    public static @Nullable ReceivingLevelScreen screen(boolean enteringOrbit, BooleanSupplier ready,
            ReceivingLevelScreen.Reason reason) {
        var t = active;
        if (t != null && enteringOrbit == t.marker.target().equals(BlockSpaceProgram.ORBITAL_SPACE.location())) {
            HandoffClientTrace.note(Minecraft.getInstance().mouseHandler.isMouseGrabbed() ? "mouse_grabbed" : "mouse_released");
            return new Loading(ready, reason, t);
        }
        return null;
    }

    public static boolean isLoadingScreen(Screen screen) {
        return screen instanceof Loading;
    }

    public static boolean replacingRenderer() {
        return active != null && isLoadingScreen(Minecraft.getInstance().screen);
    }

    public static void levelChanged(ClientLevel level) {
        var t = active;
        if (t == null) {
            return;
        }
        if (!t.inTarget(level)) {
            clear();
            return;
        }
        if (!ClientOrbitalState.hasClock()) {
            ClientOrbitalState.receiveClock(t.preview.orbitTicks());
        }
        t.preview.region().ifPresent(view -> PlanetSkyClient.receiveOrbitalView(new OrbitalView(t.preview.target(),
                view.origin(), Optional.of(view.reference()))));
        if (!level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            HandoffSurface.beginDescent(t.preview.target());
        }
        var model = new AssembledShipEntity(BlockSpaceProgram.ASSEMBLED_SHIP.get(), level);
        model.setId(t.plumeId);
        if (t.effectData != null) {
            model.getEntityData().assignValues(t.effectData);
        }
        t.proxy = model;
    }

    public static boolean turn(double yawDelta, double pitchDelta) {
        var t = active;
        var game = Minecraft.getInstance();
        if (t == null || t.switchedAt != 0 || !t.inTarget(game.level) || !(game.screen instanceof Loading)) {
            return false;
        }
        t.yaw -= yawDelta * 0.15;
        t.pitch = Math.clamp(t.pitch + pitchDelta * 0.15, -89.9, 89.9);
        if (yawDelta != 0 || pitchDelta != 0) {
            HandoffClientTrace.note("preview_mouse_input");
        }
        return true;
    }

    public static void setupCamera(Camera camera, float partialTick) {
        var t = active;
        if (t == null) {
            return;
        }
        var game = Minecraft.getInstance();
        if (!t.inTarget(game.level) || camera.getEntity() != game.player) {
            return;
        }
        long now = System.nanoTime();
        if (t.switchedAt != 0) {
            if (!(game.screen instanceof Loading) && game.options.getCameraType() != t.cameraType) {
                clear();
            } else {
                t.blendCamera(camera, now);
            }
            return;
        }
        game.options.setCameraType(t.cameraType);
        double seconds = (now - t.started) / 1e9;
        Pose estimate = t.predict(seconds);
        Pose next = estimate;
        var real = t.destination(game);
        if (real != null && now - t.started >= TRIAL_HOLD_NS && SableShipCamera.handoffReady(game, real, t.marker.seated())) {
            Pose authoritative = HandoffSablePose.renderPose(real, partialTick);
            if (authoritative != null) {
                if (t.matchingAt == 0) {
                    t.matchingAt = now;
                    recordPose("raw_error", estimate, authoritative);
                }
                double weight = smooth((now - t.matchingAt) / (MATCH_SECONDS * 1e9));
                next = new Pose(estimate.anchor().lerp(authoritative.anchor(), weight),
                        new Quaterniond(estimate.rotation()).slerp(authoritative.rotation(), weight));
                if (weight == 1 && t.drawn != null) {
                    recordPose("last_proxy_to_real", t.drawn, authoritative);
                    t.switchedAt = now;
                    int age = t.plumeStartTick + (int) ((now - t.started) / 50_000_000L);
                    plumePhases.put(real, new PlumePhase(t.plumeId, age - real.tickCount));
                    HandoffClientTrace.note("proxy_replaced");
                }
            }
        }
        t.drawn = next;
        var rotationChange = new Quaterniond(next.rotation()).mul(new Quaterniond(t.preview.orientation()).conjugate());
        var look = new Quaterniond().rotateY(Math.toRadians(t.yaw));
        look.mul(new Quaterniond(t.cameraRotation)).rotateX(Math.toRadians(-t.pitch));
        var rotatedLook = new Quaternionf(new Quaterniond(rotationChange).mul(look));
        var offset = t.cameraType.isFirstPerson() ? t.cameraOffset
                : rotate(new Quaterniond(look).mul(new Quaterniond(t.cameraRotation).conjugate()), t.cameraOffset);
        Vec3 eye = next.anchor().add(rotate(rotationChange, offset));
        if (t.switchedAt != 0) {
            t.alignPlayer(game, camera, rotatedLook);
            t.positionCorrection = eye;
            t.rotationCorrection.set(rotatedLook);
        }
        setCamera(camera, eye, rotatedLook);
    }

    private void alignPlayer(Minecraft game, Camera camera, Quaternionf rotation) {
        var angles = HandoffCameraAngles.resolve(rotation, SableShipCamera.inheritedRotation(camera),
                cameraType.isMirrored(), game.player.getYRot());
        var player = game.player;
        player.yRotO = angles.yaw();
        player.setYRot(angles.yaw());
        player.yHeadRotO = angles.yaw();
        player.setYHeadRot(angles.yaw());
        player.xRotO = angles.pitch();
        player.setXRot(angles.pitch());
    }

    private void blendCamera(Camera camera, long now) {
        if (cameraBlendAt == 0) {
            cameraBlendAt = now;
            positionCorrection = positionCorrection.subtract(camera.getPosition());
            rotationCorrection.mul(new Quaternionf(camera.rotation()).conjugate());
        }
        double weight = 1 - smooth((now - cameraBlendAt) / (CAMERA_SECONDS * 1e9));
        if (weight == 0) {
            clear();
            return;
        }
        setCamera(camera, camera.getPosition().add(positionCorrection.scale(weight)),
                new Quaternionf().slerp(rotationCorrection, (float) weight).mul(camera.rotation()));
    }

    @SubscribeEvent
    public static void renderProxy(RenderLevelStageEvent event) {
        var t = active;
        if (t == null || t.proxy == null || t.drawn == null || t.switchedAt != 0
                || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || BlockSpaceProgram.isIrisShadowPass()) {
            return;
        }
        var game = Minecraft.getInstance();
        if (!t.inTarget(game.level)) {
            return;
        }
        var poses = event.getPoseStack();
        poses.pushPose();
        var offset = t.drawn.anchor().subtract(event.getCamera().getPosition());
        poses.translate(offset.x, offset.y, offset.z);
        poses.mulPose(new Quaternionf(t.drawn.rotation()));
        var buffers = game.renderBuffers().bufferSource();
        if (t.design.hasHull()) {
            PartMeshRenderer.renderHull(t.design, poses, buffers, t.hullLight);
        }
        for (int index = 0; index < t.design.nodes().size(); index++) {
            var node = t.design.nodes().get(index);
            if (node.part() != null || node.shell() != null && !t.damaged.get(index)) {
                AssemblyViewport.renderPart(node, poses, buffers, t.lights[index], true);
            }
        }
        double tick = t.plumeStartTick + (System.nanoTime() - t.started) / 50_000_000.0;
        t.proxy.tickCount = (int) tick;
        EnginePlumeRenderer.render(t.proxy, t.design, (float) (tick - t.proxy.tickCount), poses, buffers);
        if (!t.proxy.firingEngines().isEmpty()) {
            HandoffClientTrace.note("proxy_engine");
        }
        for (byte opening : t.proxy.rcsOpenings()) {
            if (opening > 0) {
                HandoffClientTrace.note("proxy_rcs");
                break;
            }
        }
        buffers.endBatch();
        poses.popPose();
        HandoffClientTrace.note("proxy_frame");
    }

    public static boolean hides(AssembledShipEntity ship) {
        var t = active;
        return t != null && t.proxy != null && t.switchedAt == 0 && ship.getUUID().equals(t.marker.ship())
                && ship.level().dimension().location().equals(t.marker.target());
    }

    public static int plumeId(AssembledShipEntity ship, int id) {
        var phase = plumePhases.get(ship);
        return phase == null ? id : phase.id();
    }

    public static int plumeTick(AssembledShipEntity ship, int tick) {
        var phase = plumePhases.get(ship);
        return phase == null ? tick : tick + phase.tickOffset();
    }

    public static float plumeDensity(AssembledShipEntity ship, float density) {
        var t = active;
        if (t == null || t.switchedAt == 0 || !plumePhases.containsKey(ship) || !ship.getUUID().equals(t.marker.ship())) {
            return density;
        }
        float progress = (float) smooth((System.nanoTime() - t.switchedAt) / (MATCH_SECONDS * 1e9));
        return Mth.lerp(progress, t.sourceDensity, density);
    }

    static boolean retainsSurface(ResourceLocation dimension) {
        var t = active;
        return t != null && t.marker.target().equals(BlockSpaceProgram.ORBITAL_SPACE.location())
                && t.sourceDimension.equals(dimension);
    }

    public static void stopOtherSounds(SoundManager sounds) {
        var t = active;
        if (t == null || t.loops == null) {
            sounds.stop();
        } else {
            var engine = (SoundEngineAccess) ((SoundManagerAccess) sounds).bsp$soundEngine();
            var instances = List.copyOf(engine.bsp$channels().keySet());
            for (var sound : instances) {
                if (!t.loops.bsp$owns(sound)) {
                    sounds.stop(sound);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void rebindLoops(ClientTickEvent.Post event) {
        var t = active;
        if (t == null) {
            return;
        }
        var game = Minecraft.getInstance();
        if (!t.inTarget(game.level)) {
            if (System.nanoTime() - t.started > 5_000_000_000L) {
                clear();
            }
            return;
        }
        var real = t.destination(game);
        if (t.loops != null && real != null && game.player != null && SableShipSounds.frame(real, game.player) != null) {
            t.loops.bsp$rebase(t.sourceTicks, real.tickCount);
            FlightSoundAccess.bsp$flights().put(real, t.loops);
            t.loops = null;
            HandoffClientTrace.note("loops_rebound");
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        pending = null;
        plumePhases.clear();
        clear();
    }

    private boolean inTarget(@Nullable ClientLevel level) {
        return level != null && level.dimension().location().equals(marker.target());
    }

    private @Nullable AssembledShipEntity destination(Minecraft game) {
        return inTarget(game.level) && game.level.getEntity(marker.entityId()) instanceof AssembledShipEntity ship
                && ship.getUUID().equals(marker.ship()) && ship.design() != null ? ship : null;
    }

    private Pose predict(double seconds) {
        var step = HandoffMotion.angularStep(vector(preview.angularVelocity()), seconds);
        var anchor = preview.center().add(preview.velocity().scale(seconds))
                .add(rotate(step, preview.anchor().subtract(preview.center())));
        return new Pose(anchor, step.mul(preview.orientation()));
    }

    private static void recordPose(String name, Pose estimated, Pose actual) {
        HandoffExperiment.LOGGER.info(String.format(Locale.ROOT, "handoff314 %s position=%.6f angle=%.6f", name,
                estimated.anchor().distanceTo(actual.anchor()), HandoffMotion.angleDegrees(estimated.rotation(), actual.rotation())));
    }

    private static void setCamera(Camera camera, Vec3 position, Quaternionf rotation) {
        ((PreviewCameraAccess) camera).bsp$setPosition(position);
        camera.rotation().set(rotation);
        rotation.transform(camera.getLookVector().set(0, 0, -1));
        rotation.transform(camera.getUpVector().set(0, 1, 0));
        rotation.transform(camera.getLeftVector().set(-1, 0, 0));
    }

    private static Vector3d vector(Vec3 vec) {
        return new Vector3d(vec.x, vec.y, vec.z);
    }

    private static Vec3 rotate(Quaterniondc rotation, Vec3 value) {
        var v = rotation.transform(vector(value));
        return new Vec3(v.x, v.y, v.z);
    }

    private static double smooth(double weight) {
        return Mth.smoothstep(Math.clamp(weight, 0, 1));
    }

    private static void clear() {
        var t = active;
        active = null;
        if (t != null && t.loops != null) {
            t.loops.bsp$stop(Minecraft.getInstance().getSoundManager());
        }
    }

    record Pose(Vec3 anchor, Quaterniond rotation) {}

    private record PlumePhase(int id, int tickOffset) {}

    private static final class Loading extends ReceivingLevelScreen {
        private static final Component HINT = Component.translatable("flight.blockspaceprogram.handoff_waiting");
        private final LiveHandoff handoff;

        private Loading(BooleanSupplier ready, Reason reason, LiveHandoff handoff) {
            super(() -> ready.getAsBoolean() && (active != handoff || handoff.switchedAt != 0), reason);
            this.handoff = handoff;
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (System.nanoTime() - handoff.started >= 5_000_000_000L) {
                HandoffClientTrace.note("corner_hint");
                graphics.drawString(font, HINT, 8, 8, 0xFFFFFF);
            }
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override
        public void onClose() {
            if (active == handoff) {
                if (handoff.switchedAt == 0) {
                    HandoffClientTrace.note("vanilla_timeout");
                    clear();
                }
            }
            super.onClose();
        }
    }
}
