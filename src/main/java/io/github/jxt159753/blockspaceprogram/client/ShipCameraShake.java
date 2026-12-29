package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShipCameraShake {
    private static final DoubleBinaryOperator NOISE = new SimplexNoise(RandomSource.create(617L))::getValue;
    private static final long START = Util.getMillis();
    private static final List<Blast> BLASTS = new ArrayList<>();
    private static ClientLevel level;
    private static CameraShakeIntensity target = CameraShakeIntensity.NONE;
    private static CameraShakeIntensity continuousIntensity = CameraShakeIntensity.NONE;
    private static long lastFrame = -1;
    private static float appliedRoll;

    private ShipCameraShake() {}

    static Quaternionf unshakenRotation(Camera camera) {
        return new Quaternionf(camera.rotation()).rotateZ(appliedRoll * Mth.DEG_TO_RAD);
    }

    @SubscribeEvent
    public static void sample(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        updateLevel(game.level);
        if (!enabled(game)) {
            reset();
            return;
        }
        if (game.player.getVehicle() instanceof AssembledShipEntity ship) {
            target = CameraShakeIntensity.crew(thrustAcceleration(ship), ship.dynamicPressure());
        } else if (ModList.get().isLoaded("sable")) {
            target = nearbyEngines(game.level, SableShipCamera.worldEyePosition(game.player));
        } else {
            target = CameraShakeIntensity.NONE;
        }
    }

    private static double thrustAcceleration(AssembledShipEntity ship) {
        var design = ship.design();
        double throttle = ship.throttle() * 0.01;
        var firing = ship.firingEngines();
        if (design == null || throttle == 0 || firing.isEmpty()) {
            return 0;
        }
        Vec3 thrust = Vec3.ZERO;
        int index = 0;
        var settings = ship.engineSettings();
        for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
            var node = design.nodes().get(nodeIndex);
            var engines = node.engines();
            for (int i = 0; i < engines.size(); i++) {
                if (firing.get(index++)) {
                    var engine = engines.get(i);
                    thrust = thrust.add(node.thrustDirection(engine)
                            .scale(engine.performance().thrust() * settings.get(nodeIndex, i).opening()));
                }
            }
        }
        double mass = design.dryMass() + ship.fuel();
        return mass > 0 ? thrust.length() * throttle / mass : 0;
    }

    private static CameraShakeIntensity nearbyEngines(ClientLevel level, Vec3 eye) {
        var wrapping = WorldWrapping.in(level);
        double weightedThrust = 0;
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof AssembledShipEntity ship) || !ship.isFlyingShip() || ship.throttle() == 0) {
                continue;
            }
            var firing = ship.firingEngines();
            var design = ship.design();
            if (firing.isEmpty() || design == null) {
                continue;
            }
            var localEye = SableShipCamera.relativeEyePosition(ship, eye, wrapping);
            if (localEye == null) {
                continue;
            }
            double throttle = ship.throttle() * 0.01;
            int index = 0;
            var settings = ship.engineSettings();
            for (int nodeIndex = 0; nodeIndex < design.nodes().size(); nodeIndex++) {
                var node = design.nodes().get(nodeIndex);
                var engines = node.engines();
                for (int i = 0; i < engines.size(); i++) {
                    if (firing.get(index++)) {
                        var engine = engines.get(i);
                        double distance = localEye.distanceTo(node.point(engine.outlet().point()));
                        double output = throttle * settings.get(nodeIndex, i).opening();
                        weightedThrust += CameraShakeIntensity.weightedThrust(engine.performance().thrust() * output, distance);
                    }
                }
            }
        }
        return CameraShakeIntensity.observer(weightedThrust);
    }

    static void explosion(Vec3 center, float radius) {
        var game = Minecraft.getInstance();
        updateLevel(game.level);
        if (!enabled(game)) {
            return;
        }
        var eye = ModList.get().isLoaded("sable") ? SableShipCamera.worldEyePosition(game.player) : game.player.getEyePosition();
        double distance = WorldWrapping.in(game.level).delta(eye, center).length();
        double intensity = CameraShakeIntensity.explosion(radius, distance);
        if (intensity > 0) {
            BLASTS.add(new Blast(Util.getMillis(), intensity));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rotate(ViewportEvent.ComputeCameraAngles event) {
        var game = Minecraft.getInstance();
        if (game.player == null || event.getCamera() != game.gameRenderer.getMainCamera()
                || event.getCamera().getEntity() != game.player) {
            return;
        }
        float weight = HandoffTransition.orient(event, game);
        appliedRoll = 0;
        updateLevel(game.level);
        if (!enabled(game)) {
            reset();
            return;
        }

        long now = Util.getMillis();
        if (lastFrame >= 0) {
            continuousIntensity = continuousIntensity.approach(target, now - lastFrame);
        }
        lastFrame = now;
        BLASTS.removeIf(blast -> now - blast.started() >= CameraShakeIntensity.BLAST_DURATION_MILLIS);
        double impulse = 0;
        for (var blast : BLASTS) {
            double envelope = CameraShakeIntensity.blastEnvelope(now - blast.started());
            impulse = Math.max(impulse, blast.intensity() * envelope);
        }
        double degrees = continuousIntensity.roll(now - START, impulse, NOISE);
        if (degrees != 0 && weight > 0) {
            // Roll about the viewing axis so the center ray and third-person camera position stay fixed.
            float roll = (float) (degrees * weight * ShipClientConfig.SHAKE_STRENGTH.getAsDouble());
            event.setRoll(event.getRoll() + roll);
            appliedRoll = game.options.getCameraType().isMirrored() ? -roll : roll;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        updateLevel(null);
        appliedRoll = 0;
    }

    private static boolean enabled(Minecraft game) {
        return game.level != null && game.player != null && !(game.screen instanceof OrbitalMapScreen)
                && ShipClientConfig.SHAKE_ENABLED.getAsBoolean() && ShipClientConfig.SHAKE_STRENGTH.getAsDouble() > 0;
    }

    private static void updateLevel(ClientLevel current) {
        if (level != current) {
            level = current;
            reset();
        }
    }

    private static void reset() {
        target = CameraShakeIntensity.NONE;
        continuousIntensity = CameraShakeIntensity.NONE;
        lastFrame = -1;
        BLASTS.clear();
    }

    private record Blast(long started, double intensity) {}
}
