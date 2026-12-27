package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.LiveHandoff;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.assembly.JointFrames;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.orbit.Orbit;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSavedData;
import io.github.jxt159753.blockspaceprogram.sky.SkyNetworking.OrbitalView;
import java.util.BitSet;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class LiveShipHandoff {
    private static final long MATCH_NS = 150_000_000L;
    private static final long CAMERA_CONTINUITY_NS = 500_000_000L;
    private static final double CAMERA_STEP_BLOCKS = 0.04;
    private static final double CAMERA_STEP_RADIANS = Math.toRadians(0.15);
    private static @Nullable SourceFrame lastFrame;
    private static @Nullable LiveHandoff pending;
    private static long receivedAt;
    private static @Nullable LiveShipHandoff active;

    private final LiveHandoff payload;
    private final ClientLevel target;
    private final HandoffMotion.Pose initial;
    private final Vector3d center;
    private final Vector3d plotAnchor;
    private final @Nullable PlanetSkyProjection.Observer sourceSky;
    private final Vector3d eyeOffset;
    private final Vector3d focus;
    private final Quaterniond viewOffset;
    private final CameraType view;
    private final @Nullable ShipOrbitCamera orbit;
    private final double orbitDistance;
    private final ShipDesign design;
    private final JointFrames frames;
    private final BitSet damage;
    private final int[] lights;
    private @Nullable PartMeshRenderer.HandoffHull hull;
    private final EnginePlumeRenderer.Visuals plumes;
    private final SolarPanelModel.Visuals solarPanels;
    private final SableGridFinRenderer.Visuals gridFins;
    private final @Nullable FlightInstrumentSnapshot hud;
    private final @Nullable ShipFlightClient.Hud legacyHud;
    private final Quaterniondc pilotToShip;
    private final boolean pilot;
    private final long started = Util.getMillis();
    private HandoffMotion.Pose pose;
    private @Nullable ShipSoundClient.FlightSounds loops;
    private long sampleTicks;
    private long sampleAt;
    private double presented;
    private long trackingAt;
    private boolean drewProxy;
    private boolean aligned;
    private int alignedFrames;
    private long matchedAt;
    private double yaw;
    private double pitch;
    private final float initialPitch;
    private @Nullable HandoffMotion.Pose cameraLocal;
    private @Nullable PlanetSkyProjection.HandoffCorrection skyCorrection;
    private double matchWeight;

    private LiveShipHandoff(LiveHandoff payload, ClientLevel target, SourceFrame source, Minecraft game) {
        this.payload = payload;
        this.target = target;
        var state = payload.state();
        var ship = source.ship();
        design = ship.design();
        frames = JointFrames.inShip(design, state.jointPositions());
        damage = ship.damagedParts();
        view = source.view();
        initialPitch = game.player.getXRot();
        pilot = payload.marker().seated() && ship.isPilot(game.player);
        pilotToShip = ship.pilotToShipRotation();
        sampleTicks = state.orbitTicks();
        sampleAt = System.nanoTime();
        Vec3 oldAnchor = position(source.pose().anchor());
        var wrapping = WorldWrapping.in(ship.level());
        Vec3 sourceAnchor = wrapping.nearestCopy(oldAnchor, state.sourceAnchor());
        Vec3 oldEye = wrapping.nearestCopy(oldAnchor, source.eye());
        var targetOrientation = new Quaterniond(state.orientation());
        initial = new HandoffMotion.Pose(vector(state.anchor()), targetOrientation);
        center = vector(state.center());
        plotAnchor = targetOrientation.transformInverse(vector(state.anchor().subtract(state.center())));
        sourceSky = PlanetSkyProjection.atCamera(ClientOrbitalState.system(), ship.level().dimension().location(),
                source.orbitalView(), source.eye(), state.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND);
        pose = HandoffMotion.transform(source.pose(), new Quaterniond(payload.marker().rotation()),
                vector(sourceAnchor), initial.anchor());
        var inverse = new Quaterniond(source.pose().orientation()).conjugate();
        eyeOffset = inverse.transform(vector(oldEye.subtract(oldAnchor)));
        viewOffset = inverse.mul(new Quaterniond(source.rotation()));
        if (source.orbitCenter() != null) {
            var worldView = new Quaterniond(payload.marker().rotation()).mul(new Quaterniond(source.rotation()));
            orbit = new ShipOrbitCamera(SableShipCamera.isLockedView(view), worldView, pose.orientation());
            orbitDistance = oldEye.distanceTo(wrapping.nearestCopy(oldAnchor, source.orbitCenter()));
        } else {
            orbit = null;
            orbitDistance = 0;
        }
        var forward = viewOffset.transform(new Vector3d(0, 0, -1));
        double zoom = forward.dot(vector(design.bounds().getCenter()).sub(eyeOffset));
        focus = new Vector3d(eyeOffset).fma(Math.max(0, zoom), forward);
        lights = new int[design.nodes().size()];
        plumes = EnginePlumeRenderer.Visuals.capture(ship);
        solarPanels = SableSolarPanelRenderer.visuals(ship, design, source.partialTick());
        gridFins = SableGridFinRenderer.visuals(ship, design, source.partialTick());
        hud = payload.marker().seated()
                ? FlightInstrumentSnapshot.capture(ship, game.level, ship.isPilot(game.player), source.partialTick()) : null;
        legacyHud = payload.marker().seated() ? ShipFlightClient.Hud.capture(ship, game.level, source.partialTick()) : null;
        loops = ShipSoundClient.takeLoops(ship);
        FlightCaptionClient.pauseForHandoff();
    }

    public static boolean receive(LiveHandoff payload) {
        clear();
        var game = Minecraft.getInstance();
        if (game.level == null || game.player == null || !ModList.get().isLoaded("sable")
                || game.level.dimension().location().equals(payload.marker().target())
                || game.screen != null || lastFrame == null || !lastFrame.ship().getUUID().equals(payload.marker().ship())) {
            return false;
        }
        HandoffTransition.clear();
        pending = payload;
        receivedAt = Util.getMillis();
        return true;
    }

    public static void beforeLevelChange(ClientLevel level) {
        var payload = pending;
        clear();
        if (payload == null || !level.dimension().location().equals(payload.marker().target())) {
            return;
        }
        var game = Minecraft.getInstance();
        var source = lastFrame;
        if (source != null && source.ship().level() == game.level && source.ship().design() != null
                && source.ship().getUUID().equals(payload.marker().ship())) {
            active = new LiveShipHandoff(payload, level, source, game);
            ShipFlightClient.handoffStarting(source.ship(), active.pilot);
        } else {
            HandoffTransition.receive(payload.marker());
        }
    }

    public static void afterLevelChange(ClientLevel level) {
        var t = active;
        if (t == null || level != t.target) {
            return;
        }
        lastFrame = null;
        var state = t.payload.state();
        ClientOrbitalState.receiveClock(state.orbitTicks());
        var region = state.region();
        if (region != null) {
            Optional<Orbit> reference = Orbit.CODEC.parse(NbtOps.INSTANCE, region.reference()).result();
            PlanetSkyClient.receiveOrbitalView(new OrbitalView(t.payload.marker().target(), region.origin(), reference));
        }
        if (!level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            LoadedSurface.beginDescent(level);
        }
        if (t.sourceSky != null) {
            var sky = PlanetSkyProjection.atCamera(ClientOrbitalState.system(), t.payload.marker().target(),
                    PlanetSkyClient.orbitalViewIn(level), t.attachedView().position(), orbitSeconds());
            if (sky != null) {
                t.skyCorrection = PlanetSkyProjection.HandoffCorrection.between(t.sourceSky, sky,
                        new Quaterniond(t.payload.marker().rotation()));
            }
        }
    }

    static PlanetSkyProjection.@Nullable Observer correctSky(PlanetSkyProjection.@Nullable Observer observer) {
        var t = proxy();
        return observer == null || t == null || t.skyCorrection == null ? observer
                : t.skyCorrection.apply(observer, 1 - t.matchWeight);
    }

    static @Nullable ReceivingLevelScreen screen(boolean enteringOrbit, BooleanSupplier ready, ReceivingLevelScreen.Reason reason) {
        var t = active;
        if (t != null && enteringOrbit == t.target.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            return new Loading(ready, reason, t);
        }
        return null;
    }

    public static boolean transparent(@Nullable Screen screen) {
        return screen instanceof Loading;
    }

    static void sampleClock(long ticks, @Nullable UUID ship) {
        var t = proxy();
        if (t != null && ticks > t.sampleTicks && (ship == null || t.payload.marker().ship().equals(ship))) {
            t.sampleTicks = ticks;
            t.sampleAt = System.nanoTime();
        }
    }

    static double orbitSeconds() {
        var t = proxy();
        return t == null ? Double.NaN : t.payload.state().orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND + t.presented;
    }

    public static boolean turn(double yaw, double pitch) {
        var game = Minecraft.getInstance();
        var t = active;
        if (t == null || game.level != t.target) {
            return false;
        }
        if (t.orbit != null) {
            if (game.getOverlay() == null && (game.screen == null || transparent(game.screen))) {
                t.orbit.turn(yaw, pitch);
            }
            return true;
        }
        double yawChange = -yaw * 0.15;
        double pitchChange = Math.clamp(t.pitch + pitch * 0.15, -90 - t.initialPitch, 90 - t.initialPitch) - t.pitch;
        t.yaw += yawChange;
        t.pitch += pitchChange;
        if (t.cameraLocal != null) {
            var look = new Quaterniond(t.cameraLocal.orientation()).rotateY(Math.toRadians(yawChange))
                    .rotateX(Math.toRadians(-pitchChange));
            var eye = t.orbitEye(t.cameraLocal.anchor(), t.cameraLocal.orientation(), look);
            t.cameraLocal = new HandoffMotion.Pose(eye, look);
        }
        return t.matchedAt == 0;
    }

    public static boolean holdPlayer(LocalPlayer player) {
        var t = proxy();
        return t != null && player.level() == t.target && t.payload.marker().seated() && !player.isPassenger();
    }

    public static @Nullable View camera(Camera camera, float partialTick) {
        var game = Minecraft.getInstance();
        var t = active;
        if (t == null || t.orbit != null || game.level != t.target || camera.getEntity() != game.player) {
            return null;
        }
        if (t.matchedAt != 0) {
            return t.settleCamera(game, camera, partialTick);
        }

        t.advanceCamera(game, partialTick);
        var desired = t.attachedView();
        if (t.matchedAt != 0) {
            t.cameraLocal = t.localView(desired);
            t.alignPlayer(camera, game.player, desired.rotation());
        }
        return desired;
    }

    static @Nullable View orbitCamera(float partialTick) {
        var t = proxy();
        if (t == null || t.orbit == null) {
            return null;
        }
        var game = Minecraft.getInstance();
        // Sable can switch to first person in the frames before the destination mount arrives.
        game.options.setCameraType(t.view);
        t.advanceCamera(game, partialTick);
        var desired = t.attachedView();
        if (t.matchedAt != 0) {
            SableShipCamera.resumeOrbit(t.orbit);
            clear();
        }
        return desired;
    }

    private void advanceCamera(Minecraft game, float partialTick) {
        long now = System.nanoTime();
        var state = payload.state();
        double serverSeconds = (sampleTicks - state.orbitTicks()) / (double) OrbitalSavedData.TICKS_PER_SECOND;
        presented = HandoffMotion.advance(presented, serverSeconds, (now - sampleAt) / 1e9);
        var estimate = estimate();
        var ship = destination();
        var actual = ship == null ? null : SableShipRendering.handoffPose(ship, partialTick);
        var track = actual == null ? trackingPose(partialTick) : actual;
        if (track == null) {
            trackingAt = 0;
            matchWeight = 0;
            pose = estimate;
        } else {
            if (trackingAt == 0) {
                // There is no displayed proxy to reconcile when the true pose is ready for the first frame.
                trackingAt = !drewProxy && actual != null ? now - MATCH_NS : now;
            }
            // Keep both ends of the blend moving until the destination plot can take over.
            matchWeight = smooth(now - trackingAt, MATCH_NS);
            pose = matchWeight == 1 ? track : estimate.blend(track, matchWeight);
        }
        aligned = matchWeight == 1 && actual != null && SableShipCamera.handoffReady(game, ship, payload.marker().seated())
                && SableShipRendering.childrenReady(target, state.childPlots());
        if (!aligned) {
            alignedFrames = 0;
        } else if (alignedFrames >= 3) {
            matchedAt = now;
            if (loops != null) {
                ShipSoundClient.putLoops(ship, loops);
                loops = null;
            }
            FlightCaptionClient.resumeAfterHandoff();
            ShipFlightClient.handoffReady(ship);
        }
    }

    HandoffMotion.Pose estimate() {
        var state = payload.state();
        return HandoffMotion.extrapolate(initial, center, vector(state.velocity()), vector(state.acceleration()),
                vector(state.angularVelocity()), presented);
    }

    @Nullable HandoffMotion.Pose trackingPose(float partialTick) {
        return SableShipRendering.handoffPose(target, payload.state().plot(), plotAnchor, partialTick);
    }

    private View attachedView() {
        if (orbit != null) {
            var rotation = orbit.rotation(pose.orientation());
            var focus = pose.toWorld(plotAnchor.negate(new Vector3d()));
            var eye = rotation.transform(new Vector3d(0, 0, orbitDistance)).add(focus);
            return new View(position(eye), new Quaternionf(rotation));
        }
        var look = new Quaterniond(viewOffset).rotateY(Math.toRadians(yaw)).rotateX(Math.toRadians(-pitch));
        return worldView(new HandoffMotion.Pose(orbitEye(eyeOffset, viewOffset, look), look));
    }

    private Vector3dc orbitEye(Vector3dc eye, Quaterniondc from, Quaterniondc to) {
        if (view.isFirstPerson()) {
            return eye;
        }
        var turn = new Quaterniond(to).mul(new Quaterniond(from).conjugate());
        return turn.transform(new Vector3d(eye).sub(focus)).add(focus);
    }

    private HandoffMotion.Pose localView(View camera) {
        var inverse = new Quaterniond(pose.orientation()).conjugate();
        var eye = inverse.transform(vector(camera.position()).sub(pose.anchor()));
        return new HandoffMotion.Pose(eye, inverse.mul(new Quaterniond(camera.rotation())));
    }

    private View worldView(HandoffMotion.Pose local) {
        return new View(position(pose.toWorld(local.anchor())),
                new Quaternionf(new Quaterniond(pose.orientation()).mul(local.orientation())));
    }

    private void alignPlayer(Camera camera, LocalPlayer player, Quaternionf rotation) {
        var angles = HandoffCameraAngles.resolve(rotation, SableShipCamera.inheritedRotation(camera),
                view.isMirrored(), player.getYRot());
        player.yRotO = angles.yaw();
        player.setYRot(angles.yaw());
        player.yHeadRotO = angles.yaw();
        player.setYHeadRot(angles.yaw());
        player.xRotO = angles.pitch();
        player.setXRot(angles.pitch());
    }

    private @Nullable View settleCamera(Minecraft game, Camera camera, float partialTick) {
        var ship = destination();
        var current = ship == null ? null : SableShipRendering.handoffPose(ship, partialTick);
        if (current == null || game.options.getCameraType() != view) {
            clear();
            return null;
        }
        pose = current;
        var next = localView(new View(camera.getPosition(), camera.rotation()));
        double offset = cameraLocal.anchor().distance(next.anchor());
        double angle = HandoffMotion.angle(cameraLocal.orientation(), next.orientation());
        double step = Math.min(1, Math.min(CAMERA_STEP_BLOCKS / offset, CAMERA_STEP_RADIANS / angle));
        if (step == 1 && System.nanoTime() - matchedAt >= CAMERA_CONTINUITY_NS) {
            clear();
            return null;
        }
        cameraLocal = cameraLocal.blend(next, step);
        return worldView(cameraLocal);
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        var t = proxy();
        if (t != null) {
            Minecraft.getInstance().options.setCameraType(t.view);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (BlockSpaceProgram.isIrisShadowPass()) {
            return;
        }
        var t = proxy();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && t != null) {
            var stack = event.getPoseStack();
            var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            t.renderModel(stack, event.getCamera(), buffers, false);
            t.drewProxy = true;
            if (t.aligned) {
                // Count drawn frames: a long renderer frame can outlast the entire pose blend.
                t.alignedFrames++;
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && t == null) {
            capture(event.getCamera());
        }
    }

    public static void renderShadow(PoseStack stack, Camera camera) {
        var t = proxy();
        if (t != null) {
            t.renderModel(stack, camera, Minecraft.getInstance().renderBuffers().bufferSource(), true);
        }
    }

    private void renderModel(PoseStack stack, Camera camera, MultiBufferSource.BufferSource buffers, boolean shadow) {
        var offset = position(pose.anchor()).subtract(camera.getPosition());
        stack.pushPose();
        stack.translate(offset.x, offset.y, offset.z);
        stack.mulPose(new Quaternionf(pose.orientation()));
        int baseLight = LevelRenderer.getLightColor(target, BlockPos.containing(position(pose.anchor())));
        java.util.function.IntConsumer transform = node -> {
            var frame = frames.at(node);
            stack.translate(frame.origin().x(), frame.origin().y(), frame.origin().z());
            stack.mulPose(new Quaternionf(frame.rotation()));
        };
        for (int index = 0; index < lights.length; index++) {
            var world = pose.toWorld(frames.at(index).point(vector(design.nodes().get(index).bounds().getCenter())));
            lights[index] = PartRenderingClient.partLight(target, BlockPos.containing(world.x, world.y, world.z), baseLight);
        }
        if (design.hasHull()) {
            if (hull == null) {
                hull = PartMeshRenderer.bakeHandoffHull(design);
            }
            hull.render(stack, buffers, lights, transform);
        }
        PartRenderingClient.renderShipParts(design, damage, stack, buffers, true, index -> lights[index], transform);
        solarPanels.render(damage, SableSolarPanelRenderer.time(), stack, buffers, index -> lights[index], transform);
        gridFins.render(damage, stack, buffers, index -> lights[index], transform);
        if (!shadow) {
            var ship = destination();
            var visuals = ship != null && ship.isFlyingShip() ? EnginePlumeRenderer.Visuals.capture(ship) : plumes;
            EnginePlumeRenderer.render(visuals, design, payload.marker().ship(), camera.getPartialTickTime(), stack, buffers, transform);
        }
        buffers.endBatch();
        stack.popPose();
    }

    private static void capture(Camera camera) {
        var game = Minecraft.getInstance();
        lastFrame = null;
        if (!ModList.get().isLoaded("sable") || camera.getEntity() != game.player) {
            return;
        }
        var ship = SableShipRendering.cameraShip(game);
        if (ship == null || ship.design() == null) {
            return;
        }
        float partialTick = camera.getPartialTickTime();
        var pose = SableShipRendering.handoffPose(ship, partialTick);
        if (pose != null) {
            var view = game.options.getCameraType();
            var center = SableShipCamera.positionsOrbit(camera) ? SableShipCamera.shipCenter(ship, partialTick) : null;
            var rotation = center != null ? ShipCameraShake.unshakenRotation(camera) : new Quaternionf(camera.rotation());
            lastFrame = new SourceFrame(ship, pose, camera.getPosition(), rotation, partialTick, view, center,
                    PlanetSkyClient.orbitalViewIn(game.level));
        }
    }

    static @Nullable HandoffMotion.Pose renderedPose(AssembledShipEntity ship) {
        var frame = lastFrame;
        return frame != null && frame.ship() == ship ? frame.pose() : null;
    }

    static @Nullable FlightInstrumentSnapshot hud(float partialTick) {
        var t = proxy();
        return t == null || t.hud == null ? null : t.instrumentSnapshot(t.hud, partialTick);
    }

    private FlightInstrumentSnapshot instrumentSnapshot(FlightInstrumentSnapshot source, float partialTick) {
        var state = payload.state();
        Vec3 center = state.center().add(state.velocity().scale(presented))
                .add(state.acceleration().scale(0.5 * presented * presented));
        Vec3 velocity = state.velocity().add(state.acceleration().scale(presented));
        boolean orbital = target.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE);
        ShipAttitudeHud.TrackingFrame tracking;
        double altitude;
        if (orbital) {
            var view = PlanetSkyClient.orbitalViewIn(target);
            var reference = view == null ? null : view.reference().orElse(null);
            if (reference == null) {
                return source;
            }
            var system = ClientOrbitalState.system();
            double seconds = state.orbitTicks() / (double) OrbitalSavedData.TICKS_PER_SECOND + presented;
            tracking = ShipAttitudeHud.TrackingFrame.inOrbit(system.relativeState(reference, seconds),
                    center.subtract(view.regionOrigin()), velocity);
            altitude = tracking.position().length() - system.body(reference.center()).radius();
        } else {
            var planet = PlanetFlightProperties.clientIn(target.dimension().location());
            tracking = ShipAttitudeHud.TrackingFrame.onSurface(velocity);
            altitude = center.y - (planet == null ? 0 : planet.seaLevel());
        }

        var ship = destination();
        if (matchWeight > 0 && ship != null && ship.isFlyingShip()) {
            // The real HUD and the proxy converge on the same trajectory sample before the swap.
            var measured = ShipAttitudeHud.trackingFrame(target, ship, partialTick);
            tracking = new ShipAttitudeHud.TrackingFrame(tracking.position().lerp(measured.position(), matchWeight),
                    tracking.velocity().lerp(measured.velocity(), matchWeight), tracking.northPole());
            double measuredAltitude = FlightInstrumentSnapshot.altitude(ship, target, orbital, partialTick);
            if (Double.isFinite(measuredAltitude)) {
                altitude = Mth.lerp(matchWeight, altitude, measuredAltitude);
            }
        }

        // Guidance and rendezvous directions in the snapshot still use the source world's axes.
        var toSource = new Quaterniond(payload.marker().rotation()).conjugate();
        var motion = new ShipAttitudeHud.TrackingFrame(position(toSource.transform(vector(tracking.position()))),
                position(toSource.transform(vector(tracking.velocity()))), position(toSource.transform(vector(tracking.northPole()))));
        var orientation = toSource.mul(pose.orientation()).mul(pilotToShip);
        return source.withMotion(motion, orbital, altitude, orientation);
    }

    static @Nullable ShipFlightClient.Hud legacyHud(float partialTick) {
        var t = proxy();
        if (t == null || t.legacyHud == null) {
            return null;
        }
        var ship = t.destination();
        return ship != null && ship.isFlyingShip() ? ShipFlightClient.Hud.capture(ship, t.target, partialTick) : t.legacyHud;
    }

    static boolean canBufferStage() {
        var t = proxy();
        return t != null && t.pilot;
    }

    static boolean proxyActive() {
        return proxy() != null;
    }

    static boolean hides(UUID ship) {
        var t = proxy();
        return t != null && t.payload.marker().ship().equals(ship);
    }

    public static Iterable<?> visiblePlots(Iterable<?> plots) {
        var t = proxy();
        return t == null ? plots : SableShipRendering.visiblePlots(plots, t.payload.state().plot(), t.payload.state().childPlots());
    }

    static boolean keepsSound(net.minecraft.client.resources.sounds.SoundInstance sound) {
        return active != null && active.loops != null && active.loops.owns(sound);
    }

    private @Nullable AssembledShipEntity destination() {
        return target.getEntity(payload.marker().entityId()) instanceof AssembledShipEntity ship
                && ship.getUUID().equals(payload.marker().ship()) && ship.design() != null ? ship : null;
    }

    private static @Nullable LiveShipHandoff proxy() {
        var t = active;
        return t != null && t.matchedAt == 0 && Minecraft.getInstance().level == t.target ? t : null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (pending != null && Util.getMillis() - receivedAt > 30_000) {
            pending = null;
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        lastFrame = null;
    }

    static void clear() {
        pending = null;
        var t = active;
        active = null;
        if (t != null && t.matchedAt == 0) {
            FlightCaptionClient.resumeAfterHandoff();
            ShipFlightClient.clearFlightButtons();
            if (t.loops != null) {
                t.loops.stop(Minecraft.getInstance().getSoundManager());
            }
        }
    }

    static Vector3d vector(Vec3 value) {
        return new Vector3d(value.x, value.y, value.z);
    }

    private static Vec3 position(Vector3dc value) {
        return new Vec3(value.x(), value.y(), value.z());
    }

    private static double smooth(long elapsed, long duration) {
        return Mth.smoothstep(Math.clamp(elapsed / (double) duration, 0, 1));
    }

    public record View(Vec3 position, Quaternionf rotation) {}

    public interface CameraPosition {
        void bsp$setHandoffPosition(Vec3 position);
    }

    private record SourceFrame(AssembledShipEntity ship, HandoffMotion.Pose pose, Vec3 eye, Quaternionf rotation,
                               float partialTick, CameraType view, @Nullable Vec3 orbitCenter, @Nullable OrbitalView orbitalView) {}

    private static final class Loading extends ReceivingLevelScreen {
        private final LiveShipHandoff handoff;

        Loading(BooleanSupplier ready, Reason reason, LiveShipHandoff handoff) {
            super(() -> ready.getAsBoolean() && (active != handoff || handoff.matchedAt != 0), reason);
            this.handoff = handoff;
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (Util.getMillis() - handoff.started >= HandoffTransition.SHOW_HINT_MS) {
                graphics.drawString(font, HandoffTransition.WAITING, 8, 8, 0xFFFFFF);
            }
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override
        public void onClose() {
            if (active == handoff && handoff.matchedAt == 0) {
                clear();
            }
            super.onClose();
            KeyMapping.setAll();
        }
    }
}
