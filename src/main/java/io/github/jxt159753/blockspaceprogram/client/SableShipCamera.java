package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinhelpers.camera.camera_rotation.EntitySubLevelRotationHelper;
import dev.ryanhcode.sable.mixinhelpers.camera.new_camera_types.SableCameraTypes;
import dev.ryanhcode.sable.mixinterface.camera.camera_zoom.CameraZoomExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.FuelTransfer;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking;
import io.github.jxt159753.blockspaceprogram.assembly.ShipRcs;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.function.Predicate;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.lwjgl.glfw.GLFW;

public final class SableShipCamera {
    private static final KeyMapping TOGGLE_CAMERA = new KeyMapping("key.blockspaceprogram.toggle_ship_camera",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.blockspaceprogram");
    private static final long REMOUNT_GRACE_MILLIS = 5_000;
    private static final long VIEW_GRACE_MILLIS = 250;

    private static CameraType lastShipView = SableCameraTypes.SUB_LEVEL_VIEW;
    private static CameraType shortcutTarget;
    private static CameraType flightView;
    private static long remountDeadline;
    private static ResourceKey<Level> flightViewDimension;
    private static long flightViewSeenAt;
    @Nullable private static ShipOrbitCamera orbit;
    @Nullable private static Vec3 proxyOrbitPosition;

    private SableShipCamera() {}

    static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_CAMERA);
        NeoForge.EVENT_BUS.addListener(SableShipCamera::beforeFrame);
        NeoForge.EVENT_BUS.addListener(SableShipCamera::orient);
        NeoForge.EVENT_BUS.addListener(SableShipCamera::keyPressed);
        NeoForge.EVENT_BUS.addListener(SableShipCamera::mousePressed);
        NeoForge.EVENT_BUS.addListener(SableShipCamera::logout);
    }

    public static boolean cyclePerspective(Minecraft game, boolean perspectiveClick) {
        if (perspectiveClick) {
            flightView = null;
            return true;
        }

        CameraType current = game.options.getCameraType();
        // Continue within Minecraft's perspective loop so Sable runs its hooks for every step.
        if (shortcutTarget != null && shortcutTarget != current) {
            return true;
        }
        shortcutTarget = null;
        while (TOGGLE_CAMERA.consumeClick()) {
            flightView = null;
            if (game.player != null && game.player.getVehicle() instanceof AssembledShipEntity ship
                    && ship.getFirstPassenger() == game.player && cameraReady(game, ship)) {
                if (isShipView(current)) {
                    lastShipView = current;
                    shortcutTarget = CameraType.FIRST_PERSON;
                } else {
                    shortcutTarget = lastShipView;
                }
                return true;
            }
        }

        if (flightView != current && isShipView(current) && game.player != null
                && game.player.getVehicle() instanceof AssembledShipEntity ship && cameraReady(game, ship)) {
            rememberView(game, current, Util.getMillis());
        }
        return false;
    }

    private static void beforeFrame(RenderFrameEvent.Pre event) {
        var game = Minecraft.getInstance();
        var player = game.player;
        if (player == null || !player.isAlive() || player.isSpectator()) {
            flightView = null;
            return;
        }

        var vehicle = player.getVehicle();
        if (vehicle != null && !(vehicle instanceof AssembledShipEntity)) {
            flightView = null;
            return;
        }

        long now = Util.getMillis();
        if (!(vehicle instanceof AssembledShipEntity ship) || !cameraReady(game, ship)) {
            // The new plot and its passenger packet can arrive separately. Allow level loading to finish first.
            if (flightView != null && (vehicle != null || game.screen instanceof ReceivingLevelScreen)) {
                remountDeadline = now + REMOUNT_GRACE_MILLIS;
            } else if (now > remountDeadline) {
                flightView = null;
            }
            return;
        }

        CameraType current = game.options.getCameraType();
        if (current == CameraType.FIRST_PERSON && flightView != null && now <= remountDeadline) {
            // Sable drops the view when the old vehicle disappears. Its zoom lives on the same Camera across levels.
            current = flightView;
            setPerspective(game, current);
        }
        if (isShipView(current)) {
            rememberView(game, current, now);
        } else {
            flightView = null;
        }
    }

    private static void rememberView(Minecraft game, CameraType view, long now) {
        lastShipView = view;
        flightView = view;
        flightViewDimension = game.level.dimension();
        flightViewSeenAt = now;
        remountDeadline = now + REMOUNT_GRACE_MILLIS;
    }

    private static void keepDetachedView(Minecraft game, Camera camera) {
        if (flightView == null || Util.getMillis() - flightViewSeenAt > VIEW_GRACE_MILLIS) {
            return;
        }
        if (camera.isDetached()
                && game.options.getCameraType() == CameraType.FIRST_PERSON
                && game.level != null && game.level.dimension().equals(flightViewDimension)) {
            // Sable can reset the option after Camera.setup's detached argument has already been evaluated.
            // Keep the selected view while the replacement plot is arriving.
            game.options.setCameraType(flightView);
        }
    }

    private static void orient(ViewportEvent.ComputeCameraAngles event) {
        var game = Minecraft.getInstance();
        var camera = event.getCamera();
        if (!isPlayerCamera(game, camera)) {
            return;
        }
        proxyOrbitPosition = null;
        keepDetachedView(game, camera);
        var proxy = LiveShipHandoff.orbitCamera(camera.getPartialTickTime());
        if (proxy != null) {
            proxyOrbitPosition = proxy.position();
            applyOrbitAngles(event, proxy.rotation());
            return;
        }

        var plot = orbitPlot(game);
        if (plot == null) {
            if (flightView == null) {
                orbit = null;
            }
            return;
        }
        var rotation = plot.renderPose().orientation();
        applyOrbitAngles(event, new Quaternionf(orbit(game, camera, plot).rotation(rotation)));
    }

    public static boolean turnOrbit(Minecraft game, double yaw, double pitch) {
        if (game.player == null || game.getCameraEntity() != game.player || !isShipView(game.options.getCameraType())) {
            return false;
        }
        var plot = orbitPlot(game);
        if (plot == null) {
            return flightView != null;
        }
        if (game.screen == null && game.getOverlay() == null && (yaw != 0 || pitch != 0)) {
            orbit(game, game.gameRenderer.getMainCamera(), plot).turn(yaw, pitch);
        }
        return true;
    }

    private static ShipOrbitCamera orbit(Minecraft game, Camera camera, ClientSubLevel plot) {
        boolean locked = isLockedView(game.options.getCameraType());
        if (orbit == null || orbit.locked() != locked) {
            orbit = new ShipOrbitCamera(locked, new Quaterniond(ShipCameraShake.unshakenRotation(camera)),
                    plot.renderPose().orientation());
        }
        return orbit;
    }

    static void resumeOrbit(ShipOrbitCamera camera) {
        orbit = camera;
    }

    static void restoreOrbit(ViewportEvent.ComputeCameraAngles event, Quaternionfc rotation, Minecraft game) {
        var plot = orbitPlot(game);
        if (plot != null) {
            orbit = new ShipOrbitCamera(isLockedView(game.options.getCameraType()), new Quaterniond(rotation),
                    plot.renderPose().orientation());
        }
        applyOrbitAngles(event, rotation);
    }

    private static void applyOrbitAngles(ViewportEvent.ComputeCameraAngles event, Quaternionfc rotation) {
        var angles = HandoffCameraAngles.resolve(rotation, inheritedRotation(event.getCamera()), false, event.getYaw());
        event.setYaw(angles.yaw());
        event.setPitch(angles.pitch());
        event.setRoll(angles.roll());
    }

    public static boolean positionsOrbit(Camera camera) {
        var game = Minecraft.getInstance();
        return isPlayerCamera(game, camera) && orbitPlot(game) != null;
    }

    @Nullable
    public static Vec3 proxyOrbitPosition(Camera camera) {
        return isPlayerCamera(Minecraft.getInstance(), camera) ? proxyOrbitPosition : null;
    }

    private static boolean isPlayerCamera(Minecraft game, Camera camera) {
        return game.player != null && camera == game.gameRenderer.getMainCamera() && camera.getEntity() == game.player;
    }

    @Nullable
    private static ClientSubLevel orbitPlot(Minecraft game) {
        return usesShipView(game) && game.getCameraEntity() == game.player
                && Sable.HELPER.getVehicleSubLevel(game.player) instanceof ClientSubLevel plot ? plot : null;
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        orbit = null;
        proxyOrbitPosition = null;
        flightView = null;
    }

    private static void keyPressed(InputEvent.Key event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            onPress(mapping -> mapping.matches(event.getKey(), event.getScanCode()));
        }
    }

    private static void mousePressed(InputEvent.MouseButton.Post event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            onPress(mapping -> mapping.matchesMouse(event.getButton()));
        }
    }

    private static void onPress(Predicate<KeyMapping> matches) {
        var game = Minecraft.getInstance();
        if (LiveShipHandoff.transparent(game.screen)) {
            return;
        }
        boolean loading = game.screen instanceof ReceivingLevelScreen;
        if (game.getOverlay() != null || game.screen != null && !loading) {
            return;
        }
        if ((flightView != null || usesShipView(game)) && (matches.test(game.options.keyShift)
                || loading && (matches.test(game.options.keyTogglePerspective) || matches.test(TOGGLE_CAMERA)))) {
            if (loading) {
                HandoffTransition.clear();
            }
            flightView = null;
            var zoom = (CameraZoomExtension) game.gameRenderer.getMainCamera();
            zoom.sable$setZoomAmount(0);
            if (isShipView(game.options.getCameraType())) {
                setPerspective(game, CameraType.FIRST_PERSON);
            }
        }
    }

    private static boolean cameraReady(Minecraft game, AssembledShipEntity ship) {
        return ship.isFlyingShip() && game.getCameraEntity() == game.player
                && Sable.HELPER.getVehicleSubLevel(game.player) != null;
    }

    @Nullable
    static Vec3 handoffAnchor(AssembledShipEntity ship, float partialTick) {
        if (Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) {
            return plot.renderPose(partialTick).transformPosition(ship.getPosition(partialTick));
        }
        return null;
    }

    @Nullable
    static Vec3 pilotUp(AssembledShipEntity ship, float partialTick) {
        var orientation = pilotOrientation(ship, partialTick);
        if (orientation == null) {
            return null;
        }
        var nose = orientation.transformPositiveY(new Vector3d());
        return new Vec3(nose.x, nose.y, nose.z);
    }

    @Nullable
    static Quaterniond pilotOrientation(AssembledShipEntity ship, float partialTick) {
        if (Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) {
            return plot.renderPose(partialTick).orientation().mul(ship.pilotToShipRotation(), new Quaterniond());
        }
        return null;
    }

    static Vec3 linearVelocity(AssembledShipEntity ship) {
        if (Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) {
            var velocity = Sable.HELPER.getVelocity(ship.level(), plot, plot.logicalPose().rotationPoint(), new Vector3d());
            return new Vec3(velocity.x, velocity.y, velocity.z);
        }
        return Vec3.ZERO;
    }

    @Nullable
    static Vec3 shipCenter(AssembledShipEntity ship, float partialTick) {
        return Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot && plot.isFinalized()
                ? vec(plot.renderPose(partialTick).position()) : null;
    }

    static double heightAboveGround(ClientLevel level, AssembledShipEntity ship, float partialTick) {
        var bounds = ship.localRenderBounds();
        if (bounds == null || !(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return Double.NaN;
        }
        var pose = plot.renderPose(partialTick);
        var column = BlockPos.containing(WorldWrapping.in(level).fold(vec(pose.position())));
        var chunk = level.getChunkSource().getChunk(column.getX() >> 4, column.getZ() >> 4, ChunkStatus.FULL, false);
        if (chunk == null) {
            return Double.NaN;
        }
        int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX() & 15, column.getZ() & 15) + 1;
        double originY = pose.transformPosition(ship.getPosition(partialTick)).y;
        var up = pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        return FlightInstrumentReadouts.heightAboveGround(originY,
                new Vector3d(bounds.minX, bounds.minY, bounds.minZ), new Vector3d(bounds.maxX, bounds.maxY, bounds.maxZ), up, ground);
    }

    static Vector3dc dimensionGravity(ClientLevel level) {
        return DimensionPhysicsData.getGravity(level);
    }

    static double rendezvousTick(ClientLevel level, float partialTick) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return 0;
        }
        var timing = container.getInterpolation();
        return Mth.lerp(partialTick, timing.lastInterpolationTick, timing.mostRecentInterpolationTick);
    }

    static ManeuverThrottle.Plan estimateManeuver(AssembledShipEntity ship, @Nullable FuelTransfer.Reading reading,
            Vec3 worldDirection, double deltaV, double generation) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return ManeuverThrottle.Plan.MAIN_ENGINE;
        }
        var pose = plot.logicalPose();
        var center = pose.rotationPoint().sub(ship.getX(), ship.getY(), ship.getZ(), new Vector3d());
        var unit = pose.orientation().transformInverse(new Vector3d(worldDirection.x, worldDirection.y, worldDirection.z));
        return ShipRcs.estimateManeuver(ship, reading, center, unit, deltaV, generation);
    }

    @Nullable
    static ShipDocking.Craft dockingCraft(AssembledShipEntity ship, float partialTick) {
        var design = ship.design();
        if (design == null || !(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        var current = plot.logicalPose();
        var previous = plot.lastPose();
        var pose = plot.renderPose(partialTick);
        var interpolation = SubLevelContainer.getContainer(plot.getLevel()).getInterpolation();
        double ticks = interpolation.mostRecentInterpolationTick - interpolation.lastInterpolationTick;
        // The snapshot clock can advance faster or slower than the client tick while its buffer adjusts.
        double samplesPerSecond = ticks > 0.25 ? 20 / ticks : 20;
        var velocity = WorldWrapping.in(ship.level()).delta(vec(previous.position()), vec(current.position())).scale(samplesPerSecond);
        var change = current.orientation().mul(previous.orientation().conjugate(new Quaterniond()), new Quaterniond());
        var axis = new Vec3(change.x, change.y, change.z);
        double length = axis.length();
        double angle = 2 * Math.atan2(length, Math.abs(change.w));
        var angular = length > 1e-12 ? axis.scale(samplesPerSecond * Math.copySign(angle, change.w) / length) : Vec3.ZERO;
        var center = vec(pose.position());
        var origin = pose.transformPosition(ship.getPosition(partialTick));
        var ports = ship.dockingPorts().stream().map(port -> {
            int node = port.key().node();
            var segment = SableShipRendering.segment(ship, node);
            if (segment == null || segment == plot) return port;
            var local = SableShipRendering.origin(ship, segment, partialTick).add(port.center());
            var before = segment.lastPose().transformPosition(local);
            var after = segment.logicalPose().transformPosition(local);
            var speed = WorldWrapping.in(ship.level()).delta(before, after).scale(samplesPerSecond);
            var mounted = segment.renderPose(partialTick);
            return ShipDocking.mounted(port, center, origin, velocity, angular, pose.orientation(),
                    mounted.transformPosition(local), speed, mounted.orientation());
        }).toList();
        return new ShipDocking.Craft(ship.getUUID(), ship.hasDockingPilot(), ship.dockingMass(), design.hasHull(),
                center, origin, velocity, angular, new Quaterniond(pose.orientation()), ports);
    }

    private static Vec3 vec(org.joml.Vector3dc value) {
        return new Vec3(value.x(), value.y(), value.z());
    }

    static Vec3 worldEyePosition(Entity entity) {
        return Sable.HELPER.getEyePositionInterpolated(entity, 1);
    }

    @Nullable
    static Vec3 relativeEyePosition(AssembledShipEntity ship, Vec3 eye, WorldWrapping.XAxis wrapping) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot)) {
            return null;
        }
        var pose = plot.logicalPose();
        Vec3 origin = ship.position();
        Vec3 nearbyEye = wrapping.nearestCopy(pose.transformPosition(origin), eye);
        return pose.transformPositionInverse(nearbyEye).subtract(origin);
    }

    static boolean handoffReady(Minecraft game, AssembledShipEntity ship, boolean seated) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()
                || game.player == null || game.getCameraEntity() != game.player) {
            return false;
        }
        return seated ? game.player.getVehicle() == ship : ((PlayerFreezeExtension) game.player).sable$getFrozenToSubLevel() == null;
    }

    static Quaternionf inheritedRotation(Camera camera) {
        var rotation = EntitySubLevelRotationHelper.getEntityOrientation(camera.getEntity(),
                plot -> ((ClientSubLevel) plot).renderPose(), Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true),
                EntitySubLevelRotationHelper.Type.CAMERA);
        return rotation == null ? new Quaternionf() : new Quaternionf(rotation);
    }

    public static boolean usesShipView(Minecraft game) {
        return isShipView(game.options.getCameraType()) && game.player != null
                && game.player.getVehicle() instanceof AssembledShipEntity ship && ship.isFlyingShip();
    }

    public static float clampZoom(float amount) {
        return Math.max(-0.75F, amount);
    }

    public static boolean isShipView(CameraType view) {
        return isLockedView(view) || view == SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED;
    }

    static boolean isLockedView(CameraType view) {
        return view == SableCameraTypes.SUB_LEVEL_VIEW;
    }

    private static void setPerspective(Minecraft game, CameraType view) {
        game.options.setCameraType(view);
        game.gameRenderer.checkEntityPostEffect(view.isFirstPerson() ? game.getCameraEntity() : null);
        game.levelRenderer.needsUpdate();
    }
}
